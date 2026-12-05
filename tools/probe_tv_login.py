"""验证 TV 扫码登录（passport-tv-login）能否换到 access_key。

用法：
    python tools/probe_tv_login.py             # 生成二维码链接（需手机扫码）
    python tools/probe_tv_login.py --poll <auth_code>   # 轮询结果

无副作用：扫不扫都不影响现有网页登录态。
"""

import hashlib
import json
import sys
import time
import urllib.parse
import urllib.request

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

APPKEY = "4409e2ce8ffd12b8"
APPSEC = "59b43e04ad6965f34319062b478f83dd"
BASE = "https://passport.bilibili.com/x/passport-tv-login"
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"


def signed_form(path: str, params: dict) -> tuple[str, bytes]:
    query = urllib.parse.urlencode(sorted(params.items()))
    sign = hashlib.md5((query + APPSEC).encode()).hexdigest()
    body = (query + f"&sign={sign}").encode()
    return f"{BASE}/{path}", body


def request(path: str, params: dict) -> dict:
    url, body = signed_form(path, params)
    req = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "User-Agent": UA,
            "Referer": "https://www.bilibili.com/",
            "Accept": "application/json",
            "Content-Type": "application/x-www-form-urlencoded",
        },
    )
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.loads(resp.read().decode("utf-8", "replace"))


def main() -> int:
    if len(sys.argv) >= 3 and sys.argv[1] == "--poll":
        auth_code = sys.argv[2]
        params = {
            "auth_code": auth_code,
            "local_id": "0",
            "appkey": APPKEY,
            "ts": str(int(time.time())),
        }
        result = request("qrcode/poll", params)
        print("code:", result.get("code"), "message:", result.get("message"))
        data = result.get("data") or {}
        if data:
            token = data.get("access_token") or {}
            print("access_token:", (str(token.get("access_token"))[:12] + "...") if token else None)
            print("mid:", token.get("mid"), "expires_in:", token.get("expires_in"))
        return 0

    params = {"local_id": "0", "appkey": APPKEY, "ts": str(int(time.time()))}
    result = request("qrcode/auth_code", params)
    print("code:", result.get("code"), "message:", result.get("message"))
    data = result.get("data") or {}
    print("url:", data.get("url"))
    print("auth_code:", data.get("auth_code"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
