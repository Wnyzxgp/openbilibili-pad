"""探测 B 站播放进度接口。

1. GET x/web-interface/ranking/v2          取几个 bvid
2. GET x/player/v2?aid=&cid=              看 last_play_time（续播点）
3. GET x/v2/history?pn=1&ps=5             看历史列表里的 progress
4. POST x/v2/history/report               上报进度（写操作）
"""

import json
import os
import urllib.parse
import urllib.request

COOKIE_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".secrets", "cookies.txt")
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)


def load_cookies():
    try:
        with open(COOKIE_FILE, encoding="utf-8") as handle:
            return handle.read().strip()
    except OSError:
        return ""


COOKIES = load_cookies()


def csrf():
    for part in COOKIES.split(";"):
        name, _, value = part.strip().partition("=")
        if name == "bili_jct":
            return value
    return ""


def get(url):
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": UA,
            "Referer": "https://www.bilibili.com/",
            "Cookie": COOKIES,
        },
    )
    with urllib.request.urlopen(req, timeout=10) as res:
        return json.loads(res.read())


def post(url, form):
    data = urllib.parse.urlencode(form).encode()
    req = urllib.request.Request(
        url,
        data=data,
        headers={
            "User-Agent": UA,
            "Referer": "https://www.bilibili.com/",
            "Cookie": COOKIES,
            "Content-Type": "application/x-www-form-urlencoded",
        },
    )
    with urllib.request.urlopen(req, timeout=10) as res:
        return json.loads(res.read())


print("cookies:", "有" if COOKIES else "无", "csrf:", "有" if csrf() else "无")

ranking = get("https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all")
print("ranking code:", ranking.get("code"))
items = ranking.get("data", {}).get("list", [])[:3]
for item in items:
    print("  bvid:", item["bvid"], "aid:", item["aid"], "cid:", item["cid"], item["title"][:20])

if items:
    sample = items[0]
    player = get(
        f"https://api.bilibili.com/x/player/v2?aid={sample['aid']}&cid={sample['cid']}"
    )
    print("player/v2 code:", player.get("code"), "message:", player.get("message"))
    data = player.get("data") or {}
    print("  last_play_time:", data.get("last_play_time"))
    print("  keys:", list(data.keys())[:20])

history = get("https://api.bilibili.com/x/v2/history?pn=1&ps=5")
data = history.get("data")
print("history code:", history.get("code"), "message:", history.get("message"), "dataType:", type(data).__name__)
if isinstance(data, list):
    for item in data[:3]:
        print("  ", item.get("title", "")[:18], "progress=", item.get("progress"), "cid=", item.get("cid"))
elif isinstance(data, dict):
    for item in (data.get("list") or [])[:3]:
        print(
            "  ",
            item.get("title", "")[:18],
            "progress=", item.get("progress"),
            "duration=", item.get("duration"),
            "cid=", item.get("cid"),
        )

if items:
    sample = items[0]
    print("--- 上报 progress=42 ---")
    report = post(
        "https://api.bilibili.com/x/v2/history/report",
        {
            "aid": sample["aid"],
            "cid": sample["cid"],
            "progress": 42,
            "csrf": csrf(),
            "platform": "web",
        },
    )
    print("history/report:", report.get("code"), report.get("message"))

    print("--- 心跳接口 ---")
    heartbeat = post(
        "https://api.bilibili.com/x/click-interface/web/heartbeat",
        {
            "aid": sample["aid"],
            "cid": sample["cid"],
            "played_time": 42,
            "realtime": 42,
            "start_ts": 0,
            "type": 3,
            "sub_type": 0,
            "dt": 2,
            "play_type": 1,
            "csrf": csrf(),
        },
    )
    print("heartbeat:", heartbeat.get("code"), heartbeat.get("message"))

    print("--- 再读 player/v2 ---")
    again = get(
        f"https://api.bilibili.com/x/player/v2?aid={sample['aid']}&cid={sample['cid']}"
    )
    print("  last_play_time:", (again.get("data") or {}).get("last_play_time"))
