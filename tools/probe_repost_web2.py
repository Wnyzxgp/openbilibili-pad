"""探测网页版 create/dyn 的转发变体；成功立即删除。

用法：python tools/probe_repost_web2.py [dyn_id]
"""

import json
import sys
import urllib.parse
import urllib.request

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

COOKIE_FILE = r"E:\AndroidApps\OpenBilibili\tools\.secrets\cookies.txt"
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"
DEFAULT_DYN = "1270599270614958116"


def read(path: str) -> str:
    try:
        with open(path, encoding="utf-8") as fh:
            return fh.read().strip()
    except OSError:
        return ""


def csrf(cookie: str) -> str:
    for part in cookie.split(";"):
        part = part.strip()
        if part.startswith("bili_jct="):
            return part.split("=", 1)[1]
    return ""


def post_json(url: str, body: dict, cookie: str) -> dict:
    data = json.dumps(body).encode()
    req = urllib.request.Request(
        url,
        data=data,
        headers={
            "User-Agent": UA,
            "Content-Type": "application/json",
            "Referer": "https://t.bilibili.com/",
            "Cookie": cookie,
        },
    )
    return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())


def post_form(url: str, form: dict[str, str], cookie: str) -> dict:
    data = urllib.parse.urlencode(form).encode()
    req = urllib.request.Request(
        url,
        data=data,
        headers={
            "User-Agent": UA,
            "Content-Type": "application/x-www-form-urlencoded",
            "Referer": "https://t.bilibili.com/",
            "Cookie": cookie,
        },
    )
    return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())


def delete_dyn(dyn_id: str, token: str, cookie: str) -> dict:
    return post_form(
        "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/rm_dynamic",
        {"dynamic_id": dyn_id, "csrf_token": token, "csrf": token},
        cookie,
    )


def main() -> int:
    dyn_id = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DYN
    cookie = read(COOKIE_FILE)
    token = csrf(cookie)
    print("csrf len =", len(token), "dyn =", dyn_id)

    base = "https://api.bilibili.com/x/dynamic/feed/create/dyn?csrf=" + urllib.parse.quote(token)
    content = {"contents": [{"raw_text": "openbili-probe", "type": 1}]}

    variants = [
        ("repost_src {dyn_id}", {"dyn_req": {"content": content, "repost_src": {"dyn_id": dyn_id}, "scene": 4}}),
        ("repost_src str", {"dyn_req": {"content": content, "repost_src": dyn_id, "scene": 4}}),
        ("repost {dyn_id}", {"dyn_req": {"content": content, "repost": {"dyn_id": dyn_id}, "scene": 4}}),
        ("repost_src + scene 1", {"dyn_req": {"content": content, "repost_src": {"dyn_id": dyn_id}, "scene": 1}}),
    ]

    for label, body in variants:
        try:
            payload = post_json(base, body, cookie)
        except Exception as exc:  # noqa: BLE001
            print(f"[{label}] ERR {exc}")
            continue
        code = payload.get("code")
        message = str(payload.get("message"))[:40]
        print(f"[{label}] code={code} msg={message}")
        if code == 0:
            data = payload.get("data") or {}
            created = str(data.get("dyn_id_str") or data.get("dyn_id") or "")
            print("  created dyn:", created)
            if created:
                fetched = delete_dyn(created, token, cookie)
                print("  cleanup rm_dynamic ->", fetched.get("code"), str(fetched.get("message"))[:30])
            return 0
    return 0


if __name__ == "__main__":
    sys.exit(main())
