"""探测转发参数：先取一条真实动态 id，再试不同 body 形状。

用法：python tools/probe_repost_params.py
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
UA = "Mozilla/5.0 BiliDroid/7.80.0 (bbcallen@gmail.com)"


def cookies() -> str:
    try:
        with open(r"E:\AndroidApps\OpenBilibili\tools\.secrets\cookies.txt", encoding="utf-8") as fh:
            return fh.read().strip()
    except Exception:  # noqa: BLE001
        return ""


def csrf() -> str:
    for part in cookies().split(";"):
        part = part.strip()
        if part.startswith("bili_jct="):
            return part.split("=", 1)[1]
    return ""


def sign(params: dict[str, str]) -> str:
    plain = "&".join(f"{k}={v}" for k, v in sorted(params.items()))
    params["sign"] = hashlib.md5((plain + APPSEC).encode()).hexdigest()
    return urllib.parse.urlencode(sorted(params.items()))


def fetch_dyn_id() -> str:
    url = "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=all&page=1"
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Referer": "https://t.bilibili.com/", "Cookie": cookies()}
    )
    data = json.loads(urllib.request.urlopen(req, timeout=15).read().decode())
    items = (data.get("data") or {}).get("items") or []
    for item in items:
        dyn_id = str((item.get("id_str") or "")).strip()
        if dyn_id:
            return dyn_id
    return ""


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    dyn_id = fetch_dyn_id()
    print("dyn_id =", dyn_id or "(none)")
    if not dyn_id:
        return 1

    base = {
        "appkey": APPKEY,
        "ts": str(int(time.time())),
        "access_key": key,
        "mobi_app": "android",
        "platform": "android",
        "build": "7800300",
    }
    base["csrf"] = base.get("csrf") or csrf()

    variants = [
        ("json rid", {"dyn_type": 1, "rid": dyn_id, "content": "probe", "csrf": base["csrf"]}),
        ("json dynamic_id", {"dyn_type": 1, "dynamic_id": dyn_id, "content": "probe", "csrf": base["csrf"]}),
        ("json dyn_id_str", {"dyn_type": 1, "dyn_id_str": dyn_id, "content": "probe", "csrf": base["csrf"]}),
    ]
    url = "https://api.bilibili.com/x/dynamic/feed/create/dyn?" + sign(dict(base))
    for label, payload in variants:
        req = urllib.request.Request(
            url,
            data=json.dumps(payload).encode(),
            headers={"User-Agent": UA, "Content-Type": "application/json", "Referer": "https://t.bilibili.com/"},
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
