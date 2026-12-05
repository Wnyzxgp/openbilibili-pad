"""B 站直播弹幕转发中间件（blivedm 版）。

PC 上通过 blivedm 以登录态连接 B 站弹幕服务器（cookie + uid），
平板通过本机 HTTP 轮询取数据——平板自己的 WebSocket 会被链路拦截。

用法：
    python -u tools/danmaku_relay.py
    adb reverse tcp:8899 tcp:8899

接口：
    GET /danmaku?room=<roomId>&since=<lastId>
        -> {"last": <nextId>, "status": "...", "messages": [{"id","user","text"}]}
    GET /health -> {"ok": true, "rooms": [...]}
"""

import asyncio
import json
import logging
import os
import sys
import threading
import time
import urllib.parse
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import aiohttp
import blivedm

try:
    sys.stdout.reconfigure(line_buffering=True)
except Exception:  # noqa: BLE001
    pass

logging.getLogger("blivedm").setLevel(logging.WARNING)
logging.getLogger("asyncio").setLevel(logging.WARNING)

PORT = 8899
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
LEGACY_CONF_URL = "https://api.live.bilibili.com/room/v1/Danmu/getConf"
COOKIE_FILE = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), ".secrets", "cookies.txt"
)
MAX_MESSAGES = 300

rooms = {}
loop = None


def load_cookies():
    try:
        with open(COOKIE_FILE, encoding="utf-8") as handle:
            raw = handle.read().strip()
    except OSError:
        return {}
    cookies = {}
    for part in raw.split(";"):
        name, _, value = part.strip().partition("=")
        if name and value:
            cookies[name] = value
    return cookies


async def patched_init_host_server(self):
    """blivedm 默认走 getDanmuInfo，在 PC 上被 -352 风控；这里换成旧版 getConf。"""
    async with self._session.get(
        LEGACY_CONF_URL,
        headers={"User-Agent": UA, "Referer": "https://live.bilibili.com/"},
        params={"room_id": self._room_id, "platform": "pc"},
        ssl=self._ssl,
    ) as res:
        if res.status != 200:
            return False
        data = await res.json()
        if data.get("code") != 0:
            print(f"[relay] room {self._room_id} getConf code={data.get('code')}", flush=True)
            return False
        payload = data["data"]
        host_list = payload.get("host_server_list") or [
            {"host": payload.get("host"), "wss_port": 443, "port": payload.get("port")}
        ]
        host_list = [item for item in host_list if item.get("host")]
        if not host_list:
            return False
        self._host_server_list = host_list
        self._host_server_token = payload.get("token")
        return True


blivedm.BLiveClient._init_host_server = patched_init_host_server


class Collector(blivedm.BaseHandler):
    def __init__(self, state):
        super().__init__()
        self.state = state

    async def _on_danmaku(self, client, message):
        state = self.state
        state["messages"].append(
            {"id": state["next_id"], "user": message.uname, "text": message.msg}
        )
        state["next_id"] += 1
        state["status"] = "connected"
        state["last_event"] = time.time()


async def run_room(state, room_id):
    """保持一个房间的连接，断了就重连。"""
    cookies = load_cookies()
    uid = int(cookies.get("DedeUserID", "0")) if cookies else 0
    while True:
        session = None
        client = None
        try:
            session = aiohttp.ClientSession(
                cookies=cookies or None,
                timeout=aiohttp.ClientTimeout(total=10),
            )
            client = blivedm.BLiveClient(room_id, uid=uid, session=session)
            client.add_handler(Collector(state))
            await client.init_room()
            client.start()
            state["status"] = "connected"
            state["last_event"] = time.time()
            print(f"[relay] room {room_id} connected uid={uid}", flush=True)

            while True:
                await asyncio.sleep(5)
                if not client.is_running:
                    state["status"] = "reconnecting"
                    print(f"[relay] room {room_id} disconnected, retrying", flush=True)
                    break
                if time.time() - state["last_event"] > 180:
                    state["status"] = "stale"
                    print(f"[relay] room {room_id} stale, retrying", flush=True)
                    break
        except Exception as exc:  # noqa: BLE001
            state["status"] = f"error: {exc}"
            print(f"[relay] room {room_id} error: {exc}", flush=True)
        finally:
            try:
                if client is not None:
                    client.stop()
            except Exception:  # noqa: BLE001
                pass
            try:
                if session is not None:
                    await session.close()
            except Exception:  # noqa: BLE001
                pass
        await asyncio.sleep(3)


def room_state(room_id):
    state = rooms.get(room_id)
    if state is None:
        state = {
            "messages": deque(maxlen=MAX_MESSAGES),
            "next_id": 1,
            "status": "connecting",
            "last_event": time.time(),
        }
        rooms[room_id] = state
        asyncio.run_coroutine_threadsafe(run_room(state, room_id), loop)
    return state


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):  # 静默
        return

    def do_GET(self):  # noqa: N802
        parsed = urllib.parse.urlparse(self.path)
        query = urllib.parse.parse_qs(parsed.query)

        if parsed.path == "/health":
            self._json({"ok": True, "rooms": list(rooms.keys())})
            return

        if parsed.path != "/danmaku":
            self.send_error(404)
            return

        try:
            room_id = int(query.get("room", ["0"])[0])
            since = int(query.get("since", ["0"])[0])
        except ValueError:
            self.send_error(400)
            return
        if room_id <= 0:
            self.send_error(400)
            return

        state = room_state(room_id)
        messages = [m for m in state["messages"] if m["id"] > since]
        self._json(
            {
                "last": state["next_id"],
                "status": state["status"],
                "messages": messages,
            }
        )

    def _json(self, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def start_loop(ready):
    global loop
    loop = asyncio.new_event_loop()
    asyncio.set_event_loop(loop)
    ready.set()
    loop.run_forever()


def main():
    ready = threading.Event()
    threading.Thread(target=start_loop, args=(ready,), daemon=True).start()
    ready.wait()

    cookies = load_cookies()
    print(f"[relay] cookies={len(cookies)} uid={cookies.get('DedeUserID', '0')}", flush=True)

    server = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    print(f"[relay] http listening on 127.0.0.1:{PORT}", flush=True)
    print("[relay] run: adb reverse tcp:8899 tcp:8899", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
