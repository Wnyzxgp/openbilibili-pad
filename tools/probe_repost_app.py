"""探测动态转发 App 接口（appkey 签名 + access_key）。

用法：python tools/probe_repost_app.py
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
APPKEY = "4409e2ce8ffd12b8"
APPSEC = "59b43e04ad6965f34319062b478f83dd"


def sign(params: dict[str, str]) -> str:
    ordered = sorted(params.items())
    plain = "&".join(f"{k}={v}" for k, v in ordered)
    params["sign"] = hashlib.md5((plain + APPSEC).encode()).hexdigest()
    return urllib.parse.urlencode(sorted(params.items()))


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

    # 只用一个不存在的 dyn_id 试参数，验证是否通过鉴权（预期不是 -663/-101）
    attempts = [
        (
            "create/dyn (json)",
            "https://api.bilibili.com/x/dynamic/feed/create/dyn?" + sign(dict(base)),
            "json",
            {"dyn_type": 1, "rid": 1, "content": "probe", "csrf": "x"},
        ),
        (
            "create/dyn (form)",
            "https://api.bilibili.com/x/dynamic/feed/create/dyn?" + sign(dict(base)),
            "form",
            {"dyn_type": "1", "rid": "1", "content": "probe", "csrf": "x"},
        ),
    ]

    for label, url, kind, payload in attempts:
        if kind == "json":
            data = json.dumps(payload).encode()
            ctype = "application/json"
        else:
            data = urllib.parse.urlencode(payload).encode()
            ctype = "application/x-www-form-urlencoded"
        req = urllib.request.Request(
            url,
            data=data,
            headers={
                "User-Agent": "Mozilla/5.0 BiliDroid/7.80.0 (bbcallen@gmail.com)",
                "Content-Type": ctype,
                "Referer": "https://t.bilibili.com/",
            },
        )
        try:
            body = urllib.request.urlopen(req, timeout=15).read().decode()
            parsed = json.loads(body)
            print(f"[{label}] code={parsed.get('code')} msg={str(parsed.get('message'))[:50]}")
        except Exception as exc:  # noqa: BLE001
            print(f"[{label}] ERR {exc}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
