"""探测 UP 主主页相关接口。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402

MID = 946974  # 影视飓风


def get(url, referer=f"https://space.bilibili.com/{MID}/video"):
    req = urllib.request.Request(
        url,
        headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES},
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=10).read())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


checks = [
    ("relation/stat", f"https://api.bilibili.com/x/relation/stat?vmid={MID}"),
    ("upstat", f"https://api.bilibili.com/x/space/upstat?mid={MID}"),
    ("acc/info(未签名)", f"https://api.bilibili.com/x/space/acc/info?mid={MID}"),
    ("arc/search(未签名)", f"https://api.bilibili.com/x/space/arc/search?mid={MID}&pn=1&ps=10"),
    ("wbi/arc/search(未签名)", f"https://api.bilibili.com/x/space/wbi/arc/search?mid={MID}&pn=1&ps=10"),
    ("card", f"https://api.bilibili.com/x/web-interface/card?mid={MID}"),
]

for name, url in checks:
    r = get(url)
    code = r.get("code")
    data = r.get("data")
    keys = list(data.keys())[:8] if isinstance(data, dict) else type(data).__name__
    print(f"{name:24s} -> code={code} msg={str(r.get('message'))[:30]} keys={keys}")
