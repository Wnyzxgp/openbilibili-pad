"""批量探针：对多个热门直播间跑 blivedm，比较「登录态」与「匿名」的弹幕数量。"""

import asyncio
import json
import os
import sys
import urllib.request

import aiohttp
import blivedm

from blivedm_probe import UA, load_cookies, patched_init_host_server

TOP_URL = (
    "https://api.live.bilibili.com/xlive/web-interface/v1/webMain/getMoreRecList"
    "?platform=web&pwd_id=0&sort_type=online"
)


def top_rooms(limit=5):
    req = urllib.request.Request(TOP_URL, headers={"User-Agent": UA, "Referer": "https://live.bilibili.com/"})
    data = json.loads(urllib.request.urlopen(req, timeout=10).read())
    rooms = data["data"]["recommend_room_list"][:limit]
    return [(int(item["roomid"]), int(item.get("online", 0)), item.get("title", "")) for item in rooms]


class Counter_(blivedm.BaseHandler):
    def __init__(self):
        super().__init__()
        self.danmaku = []
        self.heartbeats = 0

    async def _on_danmaku(self, client, message):
        if len(self.danmaku) < 400:
            self.danmaku.append((message.uname, message.msg))

    async def _on_heartbeat(self, client, message):
        self.heartbeats += 1


async def probe(room_id, seconds, use_cookies):
    cookies = load_cookies() if use_cookies else {}
    uid = int(cookies.get("DedeUserID", "0")) if use_cookies else 0
    session = aiohttp.ClientSession(cookies=cookies or None, timeout=aiohttp.ClientTimeout(total=10))
    client = blivedm.BLiveClient(room_id, uid=uid, session=session)
    handler = Counter_()
    client.add_handler(handler)
    try:
        await client.init_room()
        client.start()
        await asyncio.sleep(seconds)
    except Exception as exc:  # noqa: BLE001
        print(f"  运行异常 {exc!r}")
    finally:
        try:
            client.stop()
            await asyncio.sleep(0.3)
        except Exception:  # noqa: BLE001
            pass
        try:
            await session.close()
        except Exception:  # noqa: BLE001
            pass
    return handler


async def main():
    seconds = int(sys.argv[1]) if len(sys.argv) > 1 else 20
    mode = sys.argv[2] if len(sys.argv) > 2 else "auth"
    use_cookies = mode != "anon"

    blivedm.BLiveClient._init_host_server = patched_init_host_server
    rooms = top_rooms(5)
    print(f"模式={'登录态' if use_cookies else '匿名'} 每房间 {seconds}s")
    for room_id, online, title in rooms:
        print(f"room={room_id} online={online} title={title[:24]}")
        handler = await probe(room_id, seconds, use_cookies)
        print(f"  弹幕={len(handler.danmaku)} 心跳={handler.heartbeats}")
        for user, text in handler.danmaku[:3]:
            print(f"    {user}: {text}")


if __name__ == "__main__":
    asyncio.run(main())
