"""验证 space 系接口：WBI 签名是否足够。"""

import hashlib
import json
import sys
import time
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402

MID = 946974
MIXIN_TAB = [
    46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49,
    33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61,
    26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36,
    20, 34, 44, 52,
]


def get(url, referer=f"https://space.bilibili.com/{MID}/video"):
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES}
    )
    return json.loads(urllib.request.urlopen(req, timeout=10).read())


def keys():
    nav = get("https://api.bilibili.com/x/web-interface/nav", "https://www.bilibili.com/")
    wbi = nav.get("data", {}).get("wbi_img", {})
    img = wbi.get("img_url", "").rsplit("/", 1)[-1].split(".")[0]
    sub = wbi.get("sub_url", "").rsplit("/", 1)[-1].split(".")[0]
    raw = img + sub
    return "".join(raw[i] for i in MIXIN_TAB[:32])


def sign(params, mixin):
    params = dict(params)
    params["wts"] = int(time.time())
    clean = {}
    for k, v in params.items():
        s = str(v)
        for ch in "!'()*":
            s = s.replace(ch, "")
        clean[k] = s
    query = urllib.parse.urlencode(sorted(clean.items()))
    w_rid = hashlib.md5((query + mixin).encode()).hexdigest()
    return f"{query}&w_rid={w_rid}"


mixin = keys()
print("mixin key len:", len(mixin))

cases = [
    ("wbi/acc/info", "https://api.bilibili.com/x/space/wbi/acc/info", {"mid": MID}),
    (
        "wbi/arc/search",
        "https://api.bilibili.com/x/space/wbi/arc/search",
        {"mid": MID, "pn": 1, "ps": 10, "order": "pubdate", "platform": "web"},
    ),
]

for name, base, params in cases:
    url = f"{base}?{sign(params, mixin)}"
    try:
        r = get(url)
        d = r.get("data")
        keys_ = list(d.keys())[:10] if isinstance(d, dict) else type(d).__name__
        print(f"{name:18s} -> code={r.get('code')} msg={str(r.get('message'))[:24]} keys={keys_}")
        if name.endswith("arc/search") and isinstance(d, dict):
            vlist = (d.get("list") or {}).get("vlist") or []
            print("   vlist:", len(vlist), "first:", (vlist[0].get("title", "")[:20] if vlist else None))
        if name.endswith("acc/info") and isinstance(d, dict):
            print("   name:", d.get("name"), "face:", str(d.get("face"))[:40])
    except Exception as exc:  # noqa: BLE001
        print(f"{name:18s} -> err {exc}")
