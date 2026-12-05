"""探测消息中心接口（回复 / 点赞）。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
COOKIE_FILE = r"E:\AndroidApps\OpenBilibili\tools\.secrets\cookies.txt"
with open(COOKIE_FILE, encoding="utf-8") as fh:
    COOKIES = fh.read().strip()


def get(url, referer="https://message.bilibili.com/"):
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES}
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=10).read())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


for name, url in (
    ("reply", "https://api.bilibili.com/x/msgfeed/reply?pn=1&ps=10&platform=web"),
    ("like", "https://api.bilibili.com/x/msgfeed/like?pn=1&ps=10&platform=web"),
    ("at", "https://api.bilibili.com/x/msgfeed/at?pn=1&ps=10&platform=web"),
):
    r = get(url)
    d = r.get("data") or {}
    items = d.get("items") or []
    print(f"{name}: code={r.get('code')} msg={str(r.get('message'))[:24]} items={len(items)}")
    if items:
        it = items[0]
        print("   keys:", sorted(it.keys())[:14])
        user = it.get("user") or {}
        print("   user:", user.get("nickname"))
        print("   item:", list((it.get("item") or {}).keys())[:8])
        print("   count:", it.get("count"), "time:", it.get("reply_time") or it.get("like_time"))
