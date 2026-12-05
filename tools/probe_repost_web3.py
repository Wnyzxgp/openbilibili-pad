"""按网页真实结构测试转发：scene=4 + web_repost_src.dyn_id_str。

用法：python tools/probe_repost_web3.py [源动态id]
"""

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
DEFAULT_DYN = "1270599270614958116"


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


def post_json(url: str, body: dict, cookie: str) -> dict:
    req = urllib.request.Request(
        url,
        data=json.dumps(body).encode(),
        headers={
            "User-Agent": UA,
            "Content-Type": "application/json",
            "Referer": "https://t.bilibili.com/",
            "Origin": "https://t.bilibili.com",
            "Cookie": cookie,
        },
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


def get_json(url: str, cookie: str) -> dict:
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Cookie": cookie, "Referer": "https://t.bilibili.com/"}
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


def form_post(url: str, form: dict[str, str], cookie: str) -> dict:
    req = urllib.request.Request(
        url,
        data=urllib.parse.urlencode(form).encode(),
        headers={
            "User-Agent": UA,
            "Content-Type": "application/x-www-form-urlencoded",
            "Referer": "https://t.bilibili.com/",
            "Cookie": cookie,
        },
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


def main() -> int:
    src = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DYN
    cookie = read(COOKIE_FILE)
    token = cookie_value(cookie, "bili_jct")
    uid = cookie_value(cookie, "DedeUserID") or "0"

    upload_id = f"{uid}_{int(time.time())}_{random.randint(1000, 9999)}"
    body = {
        "dyn_req": {
            "content": {"contents": [{"raw_text": "openbili-web", "type": 1}]},
            "scene": 4,
            "upload_id": upload_id,
            "meta": {"app_meta": {"from": "create.dynamic.web", "mobi_app": "web"}},
            "option": {"aigc": 2},
        },
        "web_repost_src": {"dyn_id_str": src},
    }
    url = (
        "https://api.bilibili.com/x/dynamic/feed/create/dyn?platform=web&csrf="
        + urllib.parse.quote(token)
    )
    created = post_json(url, body, cookie)
    data = created.get("data") or {}
    new_id = str(data.get("dyn_id_str") or "")
    print("create code=", created.get("code"), "msg=", str(created.get("message"))[:30], "id=", new_id)
    if not new_id:
        return 1

    info = get_json("https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=" + new_id, cookie)
    item = (info.get("data") or {}).get("item") or {}
    print("detail type=", item.get("type"), "has_orig=", bool(item.get("orig")))
    if item.get("orig"):
        orig = item["orig"]
        print("  转发到:", (orig.get("id_str") or "")[:20], orig.get("type"))

    cleanup = form_post(
        "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/rm_dynamic",
        {"dynamic_id": new_id, "csrf_token": token, "csrf": token},
        cookie,
    )
    print("rm ->", cleanup.get("code"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
