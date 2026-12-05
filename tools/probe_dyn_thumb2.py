"""动态点赞 REST 变体探测 v2（只读探测；成功会真的点赞）。

用法：python tools/probe_dyn_thumb2.py
"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get, csrf  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

from bili import cookies as _cookies  # noqa: E402

COOKIE = _cookies()


def raw_post(url: str, body: bytes, headers: dict) -> tuple[int, str]:
    request = urllib.request.Request(url, data=body, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, response.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as exc:  # type: ignore[attr-defined]
        return exc.code, exc.read().decode("utf-8", "replace")
    except Exception as exc:  # noqa: BLE001
        return -1, str(exc)


def main() -> int:
    raw = get("https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=video")
    data = json.loads(raw) if isinstance(raw, str) else raw
    items = (data.get("data") or {}).get("items") or []
    dyn_id = next((i.get("id_str") for i in items if i.get("id_str")), "")
    print("dyn_id:", dyn_id)
    token = csrf()
    url = "https://api.bilibili.com/x/dynamic/feed/dyn/thumb"

    base_headers = {
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
        "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Referer": "https://t.bilibili.com/",
        "Origin": "https://t.bilibili.com",
        "Accept": "application/json, text/plain, */*",
        "Cookie": COOKIE,
    }

    attempts = [
        (
            "json body {dyn_id_str, up, csrf}",
            json.dumps({"dyn_id_str": dyn_id, "up": 1, "csrf": token}).encode(),
            {**base_headers, "Content-Type": "application/json"},
        ),
        (
            "form body + t.bilibili referer",
            f"dyn_id_str={dyn_id}&up=1&csrf={token}".encode(),
            {**base_headers, "Content-Type": "application/x-www-form-urlencoded"},
        ),
        (
            "json body {dyn_id, up, csrf}",
            json.dumps({"dyn_id": dyn_id, "up": 1, "csrf": token}).encode(),
            {**base_headers, "Content-Type": "application/json"},
        ),
        (
            "form body {dyn_id_str, type=1, up=1, csrf}",
            f"dyn_id_str={dyn_id}&type=1&up=1&csrf={token}".encode(),
            {**base_headers, "Content-Type": "application/x-www-form-urlencoded"},
        ),
    ]

    attempts += [
        (
            "query csrf + json {dyn_id_str, up}",
            json.dumps({"dyn_id_str": dyn_id, "up": 1}).encode(),
            {**base_headers, "Content-Type": "application/json"},
            f"{url}?csrf={token}",
        ),
        (
            "query csrf + form {dyn_id_str, up}",
            f"dyn_id_str={dyn_id}&up=1".encode(),
            {**base_headers, "Content-Type": "application/x-www-form-urlencoded"},
            f"{url}?csrf={token}",
        ),
        (
            "query csrf + form {dyn_id_str, up, type=1}",
            f"dyn_id_str={dyn_id}&up=1&type=1".encode(),
            {**base_headers, "Content-Type": "application/x-www-form-urlencoded"},
            f"{url}?csrf={token}",
        ),
    ]

    for label, body, headers, *rest in attempts:
        if rest:
            headers = headers
            target = rest[0]
        else:
            target = url
        status, text = raw_post(target, body, headers)
        try:
            parsed = json.loads(text)
            code, msg = parsed.get("code"), parsed.get("message")
        except Exception:  # noqa: BLE001
            code, msg = "?", text[:80]
        print(f"[{label}] http={status} code={code} msg={msg}")
    return 0

    for label, body, headers in attempts:
        status, text = raw_post(url, body, headers)
        try:
            parsed = json.loads(text)
            code, msg = parsed.get("code"), parsed.get("message")
        except Exception:  # noqa: BLE001
            code, msg = "?", text[:80]
        print(f"[{label}] http={status} code={code} msg={msg}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
