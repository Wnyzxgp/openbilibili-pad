"""转发参数探测 v2：把参数放进 query。

用法：python tools/probe_repost_query.py
"""

import hashlib
import json
import sys
import time
import urllib.parse
import urllib.request

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"
COOKIE_FILE = r"E:\AndroidApps\OpenBilibili\tools\.secrets\cookies.txt"
APPKEY = "4409e2ce8ffd12b8"
APPSEC = "59b43e04ad6965f34319062b478f83dd"
UA = "Mozilla/5.0 BiliDroid/7.80.0 (bbcallen@gmail.com)"
DYN_ID = "1270599270614958116"


def csrf() -> str:
    try:
        with open(COOKIE_FILE, encoding="utf-8") as fh:
            raw = fh.read().strip()
    except OSError:
        return ""
    for part in raw.split(";"):
        part = part.strip()
        if part.startswith("bili_jct="):
            return part.split("=", 1)[1]
    return ""


def call(params: dict[str, str], label: str, body: dict | None = None) -> None:
    p = dict(params)
    plain = "&".join(f"{k}={v}" for k, v in sorted(p.items()))
    p["sign"] = hashlib.md5((plain + APPSEC).encode()).hexdigest()
    url = "https://api.bilibili.com/x/dynamic/feed/create/dyn?" + urllib.parse.urlencode(
        sorted(p.items())
    )
    data = json.dumps(body).encode() if body is not None else b""
    req = urllib.request.Request(
        url,
        data=data,
        headers={
            "User-Agent": UA,
            "Referer": "https://t.bilibili.com/",
            "Content-Type": "application/json",
        },
    )
    try:
        payload = json.loads(urllib.request.urlopen(req, timeout=15).read().decode())
        code = payload.get("code")
        message = str(payload.get("message"))[:40]
        print(f"[{label}] code={code} msg={message}")
    except Exception as exc:  # noqa: BLE001
        print(f"[{label}] ERR {exc}")


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    base = {
        "appkey": APPKEY,
        "ts": str(int(time.time())),
        "access_key": key,
        "mobi_app": "android",
        "platform": "android",
        "build": "7800300",
    }
    token = csrf()

    all_in_query = dict(base)
    all_in_query.update(
        {"dyn_type": "1", "rid": DYN_ID, "content": "probe", "csrf": token}
    )
    call(all_in_query, "all-in-query")

    body = {"dyn_type": 1, "rid": int(DYN_ID), "content": "probe", "csrf": token}
    call(base, "query-basic + json body", body=body)

    return 0


if __name__ == "__main__":
    sys.exit(main())
