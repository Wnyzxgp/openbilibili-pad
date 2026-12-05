"""blivedm 探针：验证登录态下能否收到 DANMU_MSG。

用法：
    python tools/blivedm_probe.py <room_id> [秒数] [--cookies]
"""

import asyncio
import os
import sys
from collections import Counter

import aiohttp
import blivedm

LEGACY_CONF_URL = "https://api.live.bilibili.com/room/v1/Danmu/getConf"


async def patched_init_host_server(self):
    """用旧版 getConf 替换 blivedm 默认的 getDanmuInfo（后者在 PC 上被 -352 风控）。"""
    async with self._session.get(
        LEGACY_CONF_URL,
        headers={"User-Agent": UA, "Referer": "https://live.bilibili.com/"},
        params={"room_id": self._room_id, "platform": "pc"},
        ssl=self._ssl,
    ) as res:
        if res.status != 200:
            print(f"getConf status={res.status}")
            return False
        data = await res.json()
        if data.get("code") != 0:
            print(f"getConf code={data.get('code')} msg={data.get('message')}")
            return False
        payload = data["data"]
        host_list = payload.get("host_server_list") or [
            {"host": payload.get("host"), "wss_port": 443, "port": payload.get("port")}
        ]
        host_list = [item for item in host_list if item.get("host")]
        if not host_list:
            print("getConf 没有可用 host")
            return False
        self._host_server_list = host_list
        self._host_server_token = payload.get("token")
        print(f"getConf ok host={host_list[0].get('host')} tokenLen={len(payload.get('token') or '')}")
        return True

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)

COOKIE_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".secrets", "cookies.txt")


def load_cookies():
    """把 'a=b; c=d' 解析成 dict。"""
    cookies = {}
    try:
        with open(COOKIE_FILE, encoding="utf-8") as handle:
            raw = handle.read().strip()
    except OSError:
        return cookies
    for part in raw.split(";"):
        name, _, value = part.strip().partition("=")
        if name and value:
            cookies[name] = value
    return cookies


class ProbeHandler(blivedm.BaseHandler):
    def __init__(self):
        super().__init__()
        self.counts = Counter()
        self.danmaku = []
        self.first_packet = True

    def _on_danmaku(self, client, message):
        self.counts["danmaku"] += 1
        if len(self.danmaku) < 5:
            self.danmaku.append((message.uname, message.msg))

    def _on_heartbeat(self, client, message):
        self.counts["heartbeat"] += 1

    def _on_gift(self, client, message):
        self.counts["gift"] += 1


async def main():
    room_id = int(sys.argv[1])
    seconds = int(sys.argv[2]) if len(sys.argv) > 2 else 30
    use_cookies = "--cookies" in sys.argv

    cookies = load_cookies() if use_cookies else {}
    uid = int(cookies.get("DedeUserID", "0")) if use_cookies else 0
    print(f"room={room_id} uid={uid} cookies={len(cookies)} 秒数={seconds}")

    blivedm.BLiveClient._init_host_server = patched_init_host_server

    session = aiohttp.ClientSession(
        cookies=cookies or None,
        timeout=aiohttp.ClientTimeout(total=10),
    )
    client = blivedm.BLiveClient(room_id, uid=uid, session=session)
    handler = ProbeHandler()
    client.add_handler(handler)

    try:
        await client.init_room()
        client.start()
        await asyncio.sleep(0.8)
        print(f"真实房间 {client._room_id} 主播 {client._room_owner_uid}")
        await asyncio.sleep(seconds)
    except Exception as exc:  # noqa: BLE001
        print("运行异常:", repr(exc))
    finally:
        try:
            client.stop()
            await asyncio.sleep(0.5)
        except Exception as exc:  # noqa: BLE001
            print("停止异常:", repr(exc))
        try:
            await session.close()
        except Exception:  # noqa: BLE001
            pass

    print("统计:", dict(handler.counts))
    for user, text in handler.danmaku:
        print(f"  {user}: {text}")


if __name__ == "__main__":
    asyncio.run(main())
