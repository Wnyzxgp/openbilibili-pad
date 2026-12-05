"""转发参数矩阵探测：每次创建后查详情确认是否为转发卡片（has_orig），然后删除。

用法：python tools/probe_repost_matrix.py [源动态id]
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


def http(url: str, cookie: str, data: bytes | None = None, ctype: str = "application/json") -> dict:
    headers = {"User-Agent": UA, "Referer": "https://t.bilibili.com/", "Cookie": cookie}
    if data is not None:
        headers["Content-Type"] = ctype
    req = urllib.request.Request(url, data=data, headers=headers)
    try:
        return json.loads(urllib.request.urlopen(req, timeout=20).read().decode())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


def main() -> int:
    src = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DYN
    cookie = read(COOKIE_FILE)
    token = next((p.strip().split("=", 1)[1] for p in cookie.split(";") if p.strip().startswith("bili_jct=")), "")

    # 取源动态作者 mid（repost_src.uid 可能必填）
    detail = http("https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=" + src, cookie)
    item = (detail.get("data") or {}).get("item") or {}
    author = (item.get("modules") or {}).get("module_author") or {}
    src_uid = int(author.get("mid") or 0)
    print("src type=", item.get("type"), "src_uid=", src_uid)

    content = {"contents": [{"raw_text": "openbili-matrix", "type": 1}]}
    variants = [
        ("A scene4 dyn_id int", {"dyn_req": {"content": content, "repost_src": {"dyn_id": int(src)}, "scene": 4}}),
        ("B scene4 + uid", {"dyn_req": {"content": content, "repost_src": {"dyn_id": int(src), "uid": src_uid}, "scene": 4}}),
        ("C scene4 no content", {"dyn_req": {"repost_src": {"dyn_id": int(src)}, "scene": 4}}),
        ("D scene1 dyn_id int", {"dyn_req": {"content": content, "repost_src": {"dyn_id": int(src)}, "scene": 1}}),
        ("E scene4 + meta", {"dyn_req": {"content": content, "repost_src": {"dyn_id": int(src)}, "scene": 4,
                                          "meta": {"app_meta": {"from": "create.dynamic.web", "mobi_app": "web"}}}}),
        ("F field repost", {"dyn_req": {"content": content, "repost": {"dyn_id": int(src)}, "scene": 4}}),
    ]

    for label, body in variants:
        created = http(
            "https://api.bilibili.com/x/dynamic/feed/create/dyn?csrf=" + urllib.parse.quote(token),
            cookie,
            json.dumps(body).encode(),
        )
        data = created.get("data") or {}
        new_id = str(data.get("dyn_id_str") or "")
        print(f"[{label}] code={created.get('code')} msg={str(created.get('message'))[:24]} id={new_id[:18]}")
        if not new_id:
            continue
        info = http("https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id=" + new_id, cookie)
        item2 = (info.get("data") or {}).get("item") or {}
        print("    detail type=", item2.get("type"), "has_orig=", bool(item2.get("orig")))
        form = urllib.parse.urlencode({"dynamic_id": new_id, "csrf_token": token, "csrf": token}).encode()
        cleaned = http(
            "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/rm_dynamic",
            cookie,
            form,
            "application/x-www-form-urlencoded",
        )
        print("    rm ->", cleaned.get("code"))
        if item2.get("orig"):
            print("    >>> 命中转发参数:", label)
            return 0
    return 0


if __name__ == "__main__":
    sys.exit(main())
