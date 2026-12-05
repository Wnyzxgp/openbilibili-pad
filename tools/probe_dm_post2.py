"""弹幕发送 v2：带 WBI 签名 / 视频页 Referer 逐项试，成功后立即撤回。

用法：python tools/probe_dm_post2.py
"""

import hashlib
import json
import sys
import time
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, csrf, get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"
)

MIXIN_TAB = [
    46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
    27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
    37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
    22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
]


def mixin_key() -> str:
    nav = get("https://api.bilibili.com/x/web-interface/nav", "https://www.bilibili.com/")
    wbi = (nav.get("data") or {}).get("wbi_img") or {}
    img = (wbi.get("img_url") or "").rsplit("/", 1)[-1].split(".")[0]
    sub = (wbi.get("sub_url") or "").rsplit("/", 1)[-1].split(".")[0]
    raw = img + sub
    return "".join(raw[i] for i in MIXIN_TAB[:32])


def wbi_query(params: dict, mixin: str) -> str:
    params = dict(params)
    params["wts"] = int(time.time())
    clean = {k: str(v) for k, v in params.items() if v not in (None, "")}
    clean = {
        k: "".join(ch for ch in v if ch not in "!'()*") for k, v in clean.items()
    }
    query = urllib.parse.urlencode(sorted(clean.items()))
    digest = hashlib.md5((query + mixin).encode()).hexdigest()
    return f"{query}&w_rid={digest}"


def http(url: str, body: bytes, referer: str) -> dict:
    request = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "User-Agent": UA,
            "Referer": referer,
            "Origin": "https://www.bilibili.com",
            "Content-Type": "application/x-www-form-urlencoded",
            "Cookie": cookies(),
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.loads(response.read().decode("utf-8", "replace"))
    except urllib.error.HTTPError as exc:  # type: ignore[attr-defined]
        return json.loads(exc.read().decode("utf-8", "replace") or "{}")


def form(fields: dict) -> bytes:
    return urllib.parse.urlencode(fields).encode()


def main() -> int:
    bvid = "BV1GJ411x7h7"
    view = get(f"https://api.bilibili.com/x/web-interface/view?bvid={bvid}")
    data = view.get("data") or {}
    cid = data.get("cid")
    token = csrf()
    referer = f"https://www.bilibili.com/video/{bvid}"
    print("cid:", cid, "csrf:", token[:6])

    base = {
        "type": "1",
        "oid": str(cid),
        "msg": "",
        "progress": "2000",
        "color": "16777215",
        "fontsize": "25",
        "pool": "0",
        "mode": "1",
        "plat": "1",
        "csrf": token,
    }
    mixin = mixin_key()

    attempts = []
    for idx, (label, extra, signed) in enumerate(
        [
            ("plain+video referer+bvid", {"bvid": bvid, "rnd": int(time.time())}, False),
            ("wbi signed + bvid", {"bvid": bvid, "rnd": int(time.time())}, True),
        ]
    ):
        fields = dict(base)
        fields["msg"] = f"openbili-t{idx}-{int(time.time()) % 10000}"
        fields.update(extra)
        url = "https://api.bilibili.com/x/v2/dm/post"
        if signed:
            url = f"{url}?{wbi_query({'type': 1, 'oid': cid, 'plat': 1}, mixin)}"
        result = http(url, form(fields), referer)
        print(f"[{label}] code={result.get('code')} msg={result.get('message')}")
        payload = result.get("data") or {}
        dmid = payload.get("dmid") or payload.get("dm_id")
        if result.get("code") == 0 and dmid:
            attempts.append(dmid)
            print("  dmid:", dmid)
            recall = http(
                "https://api.bilibili.com/x/v2/dm/recall",
                form({"dmid": str(dmid), "cid": str(cid), "csrf": token}),
                referer,
            )
            print("  recall ->", recall.get("code"), recall.get("message"))
            break
    if not attempts:
        print("no dmid returned")
    return 0


if __name__ == "__main__":
    sys.exit(main())
