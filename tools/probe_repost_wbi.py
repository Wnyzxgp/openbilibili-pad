"""带 w_ 参数 + WBI 签名的转发测试（目标：让附言生效）。

用法：python tools/probe_repost_wbi.py
"""

import hashlib
import json
import random
import sys
import time
import urllib.parse
import urllib.request

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

COOKIE_FILE = r"E:\AndroidApps\OpenBilibili\tools\.secrets\cookies.txt"
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/126.0"
SRC_DYN = "1270599270614958116"
MIXIN_TAB = [
    46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
    27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
    37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
    22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
]


def read(path: str) -> str:
    try:
        with open(path, encoding="utf-8") as fh:
            return fh.read().strip()
    except OSError:
        return ""


def cookie_value(cookie: str, name: str) -> str:
    for part in cookie.split(";"):
        part = part.strip()
        if part.startswith(name + "="):
            return part.split("=", 1)[1]
    return ""


def get_json(url: str, cookie: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Cookie": cookie, "Referer": "https://www.bilibili.com/"})
    return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())


def post_json(url: str, body: dict, cookie: str) -> dict:
    req = urllib.request.Request(
        url,
        data=json.dumps(body).encode(),
        headers={
            "User-Agent": UA,
            "Cookie": cookie,
            "Content-Type": "application/json",
            "Referer": "https://t.bilibili.com/",
            "Origin": "https://t.bilibili.com",
        },
    )
    return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())


def wbi_keys(cookie: str) -> tuple[str, str]:
    nav = get_json("https://api.bilibili.com/x/web-interface/nav", cookie)
    wbi = ((nav.get("data") or {}).get("wbi_img") or {})
    img = (wbi.get("img_url") or "").rsplit("/", 1)[-1].split(".")[0]
    sub = (wbi.get("sub_url") or "").rsplit("/", 1)[-1].split(".")[0]
    raw = img + sub
    mixin = "".join(raw[i] for i in MIXIN_TAB if i < len(raw))[:32]
    return img, mixin


def sign(params: dict[str, str], mixin: str) -> str:
    params = dict(params)
    params["wts"] = str(int(time.time()))
    ordered = "&".join(
        f"{urllib.parse.quote(k, safe='')}={urllib.parse.quote(str(v), safe='')}"
        for k, v in sorted(params.items())
        if v is not None
    )
    params["w_rid"] = hashlib.md5((ordered + mixin).encode()).hexdigest()
    return urllib.parse.urlencode(sorted(params.items()))


def main() -> int:
    cookie = read(COOKIE_FILE)
    token = cookie_value(cookie, "bili_jct")
    uid = cookie_value(cookie, "DedeUserID")
    _, mixin = wbi_keys(cookie)
    print("mixin len =", len(mixin))

    text = "带签名附言TEST"
    upload_id = f"{uid}_{int(time.time())}_{random.randint(1000, 9999)}"
    meta = {"app_meta": {"from": "create.dynamic.web", "mobi_app": "web"}}
    content = {"contents": [{"raw_text": text, "type": 1}]}
    body = {
        "dyn_req": {
            "content": content,
            "scene": 4,
            "upload_id": upload_id,
            "meta": meta,
            "option": {"aigc": 2},
        },
        "web_repost_src": {"dyn_id_str": SRC_DYN},
    }
    params = {
        "platform": "web",
        "csrf": token,
        "w_dyn_req.upload_id": upload_id,
        "w_dyn_req.meta": json.dumps(meta, separators=(",", ":")),
    }
    url = "https://api.bilibili.com/x/dynamic/feed/create/dyn?" + sign(params, mixin)
    created = post_json(url, body, cookie)
    data = created.get("data") or {}
    dyn = str(data.get("dyn_id_str") or "")
    print("create:", created.get("code"), created.get("message"), dyn)
    if not dyn:
        return 1

    info = get_json("https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=" + dyn, cookie)
    item = (info.get("data") or {}).get("item") or {}
    md = (item.get("modules") or {}).get("module_dynamic") or {}
    print("type:", item.get("type"), "desc:", json.dumps(md.get("desc") or {}, ensure_ascii=False)[:120])

    rm = post_json  # placeholder to satisfy linters
    del rm
    form = urllib.parse.urlencode({"dynamic_id": dyn, "csrf_token": token, "csrf": token}).encode()
    req = urllib.request.Request(
        "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/rm_dynamic",
        data=form,
        headers={
            "User-Agent": UA,
            "Cookie": cookie,
            "Content-Type": "application/x-www-form-urlencoded",
            "Referer": "https://t.bilibili.com/",
        },
    )
    cleaned = json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    print("rm:", cleaned.get("code"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
