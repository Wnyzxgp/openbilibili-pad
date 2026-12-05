"""用 App 签名（手机端 appkey）+ access_key 调用 dynamic_repost/repost 探测。

用法：python tools/probe_repost_vc.py [dyn_id]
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
APPKEY = "1d8b6e7d45233436"
APPSEC = "560c52ccd288fed045859ed18bffd973"
UA = "Mozilla/5.0 BiliDroid/8.10.0 (bbcallen@gmail.com)"
DEFAULT_DYN = "1270599270614958116"


def read(path: str) -> str:
    try:
        with open(path, encoding="utf-8") as fh:
            return fh.read().strip()
    except OSError:
        return ""


def csrf() -> str:
    for part in read(COOKIE_FILE).split(";"):
        part = part.strip()
        if part.startswith("bili_jct="):
            return part.split("=", 1)[1]
    return ""


def signed_query(params: dict[str, str]) -> str:
    plain = "&".join(f"{k}={v}" for k, v in sorted(params.items()))
    params = dict(params)
    params["sign"] = hashlib.md5((plain + APPSEC).encode()).hexdigest()
    return urllib.parse.urlencode(sorted(params.items()))


def attempt(label: str, url: str, form: dict[str, str], cookie: str = "") -> None:
    data = urllib.parse.urlencode(form).encode()
    headers = {
        "User-Agent": UA,
        "Content-Type": "application/x-www-form-urlencoded",
        "Referer": "https://t.bilibili.com/",
    }
    if cookie:
        headers["Cookie"] = cookie
    req = urllib.request.Request(url, data=data, headers=headers)
    try:
        body = urllib.request.urlopen(req, timeout=15).read().decode()
        payload = json.loads(body)
        print(f"[{label}] code={payload.get('code')} msg={str(payload.get('message'))[:40]}")
    except Exception as exc:  # noqa: BLE001
        print(f"[{label}] ERR {exc}")


def main() -> int:
    dyn_id = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DYN
    key = read(KEY_FILE)
    base = "https://api.vc.bilibili.com/dynamic_repost/v1/dynamic_repost/repost"

    common = {
        "appkey": APPKEY,
        "ts": str(int(time.time())),
        "access_key": key,
        "mobi_app": "android",
        "platform": "android",
        "build": "8100000",
    }

    # 1) 仅签名 + access_key + form
    attempt(
        "signed+access_key",
        f"{base}?{signed_query(dict(common))}",
        {"dynamic_id": dyn_id, "content": "probe"},
    )

    # 2) 额外带 csrf（网页口径）
    build2 = dict(common)
    build2["csrf"] = csrf()
    attempt(
        "signed+csrf",
        f"{base}?{signed_query(build2)}",
        {"dynamic_id": dyn_id, "content": "probe", "csrf": csrf()},
    )

    # 3) 纯网页 Cookie 口径（不签名）
    attempt(
        "cookie-only",
        base,
        {"dynamic_id": dyn_id, "content": "probe", "csrf": csrf()},
        cookie=read(COOKIE_FILE),
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
