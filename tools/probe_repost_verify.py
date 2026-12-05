"""创建一条 scene=1 + repost_src 的动态，读取详情确认是否为转发卡片，然后删除。

用法：python tools/probe_repost_verify.py [dyn_id]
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


def request(url: str, cookie: str, data: bytes | None = None, ctype: str = "application/json") -> dict:
    headers = {"User-Agent": UA, "Referer": "https://t.bilibili.com/", "Cookie": cookie}
    if data is not None:
        headers["Content-Type"] = ctype
    req = urllib.request.Request(url, data=data, headers=headers)
    return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())


def main() -> int:
    dyn_id = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DYN
    cookie = read(COOKIE_FILE)
    token = next((p.strip().split("=", 1)[1] for p in cookie.split(";") if p.strip().startswith("bili_jct=")), "")

    body = {
        "dyn_req": {
            "content": {"contents": [{"raw_text": "openbili-verify", "type": 1}]},
            "repost_src": {"dyn_id": dyn_id},
            "scene": 1,
        }
    }
    created = request(
        "https://api.bilibili.com/x/dynamic/feed/create/dyn?csrf=" + urllib.parse.quote(token),
        cookie,
        json.dumps(body).encode(),
    )
    data = created.get("data") or {}
    new_id = str(data.get("dyn_id_str") or "")
    print("create code=", created.get("code"), "dyn_type=", data.get("dyn_type"), "id=", new_id)
    if not new_id:
        return 1

    detail = request(
        "https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=" + new_id, cookie
    )
    item = (detail.get("data") or {}).get("item") or {}
    print("detail code=", detail.get("code"), "type=", item.get("type"), "has_orig=", bool(item.get("orig")))
    modules = item.get("modules") or {}
    dyn = modules.get("module_dynamic") or {}
    print("  desc_text=", ((modules.get("module_desc") or {}).get("text") or "")[:40])
    print("  dynamic_keys=", sorted(dyn.keys())[:6])
    if item.get("orig"):
        orig = item["orig"]
        print("  orig.type=", orig.get("type"), "orig.id=", (orig.get("id_str") or "")[:20])

    form = urllib.parse.urlencode({"dynamic_id": new_id, "csrf_token": token, "csrf": token}).encode()
    cleaned = request(
        "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/rm_dynamic",
        cookie,
        form,
        "application/x-www-form-urlencoded",
    )
    print("rm ->", cleaned.get("code"), cleaned.get("message"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
