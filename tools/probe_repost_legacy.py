"""用传统 dynamic_svr/create（type=1 转发）测试，成功后查详情并删除。

用法：python tools/probe_repost_legacy.py [源动态id]
"""

import json
import sys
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


def form_post(url: str, form: dict[str, str], cookie: str) -> dict:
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
    try:
        return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


def get_json(url: str, cookie: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Cookie": cookie, "Referer": "https://t.bilibili.com/"})
    try:
        return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


def main() -> int:
    src = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DYN
    cookie = read(COOKIE_FILE)
    token = next((p.strip().split("=", 1)[1] for p in cookie.split(";") if p.strip().startswith("bili_jct=")), "")

    form = {
        "dynamic_id": "0",
        "type": "1",
        "rid": src,
        "content": "openbili-legacy",
        "up_choose_comment": "0",
        "up_close_comment": "0",
        "extension": json.dumps({"emoji_type": 1, "from": {"emoji_type": 1}, "flag_cfg": {}}),
        "at_uids": "",
        "ctrl": "[]",
        "csrf_token": token,
        "csrf": token,
    }
    res = form_post("https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/create", form, cookie)
    data = res.get("data") or {}
    new_id = str(data.get("dynamic_id_str") or data.get("dynamic_id") or "")
    print("create code=", res.get("code"), "msg=", str(res.get("message"))[:30], "id=", new_id)
    if not new_id:
        return 1

    info = get_json("https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=" + new_id, cookie)
    item = (info.get("data") or {}).get("item") or {}
    print("detail code=", info.get("code"), "type=", item.get("type"), "has_orig=", bool(item.get("orig")))
    if item.get("orig"):
        print("  转发目标:", (item["orig"].get("id_str") or "")[:20], item["orig"].get("type"))

    cleanup = form_post(
        "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/rm_dynamic",
        {"dynamic_id": new_id, "csrf_token": token, "csrf": token},
        cookie,
    )
    print("rm ->", cleanup.get("code"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
