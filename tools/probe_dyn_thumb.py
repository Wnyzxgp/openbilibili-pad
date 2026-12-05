"""探测动态点赞的所有候选接口（只读，失败无副作用；成功会真的点赞，需手动取消）。

用法：python tools/probe_dyn_thumb.py
"""

import json
import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get, post, csrf  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def first_dyn_id() -> str:
    raw = get("https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=video")
    data = json.loads(raw) if isinstance(raw, str) else raw
    items = (data.get("data") or {}).get("items") or []
    for item in items:
        dyn_id = (item.get("id_str") or "")
        if dyn_id:
            return dyn_id
    return ""


def main() -> int:
    dyn_id = first_dyn_id()
    print("dyn_id:", dyn_id)
    if not dyn_id:
        return 1

    token = csrf()
    print("csrf:", (token[:6] + "...") if token else "(none)")

    candidates = [
        (
            "form: x/dynamic/feed/dyn/thumb (dyn_id_str,up)",
            "https://api.bilibili.com/x/dynamic/feed/dyn/thumb",
            {"dyn_id_str": dyn_id, "up": "1", "csrf": token},
        ),
        (
            "form: x/dynamic/feed/dyn/thumb (dyn_id_str,type)",
            "https://api.bilibili.com/x/dynamic/feed/dyn/thumb",
            {"dyn_id_str": dyn_id, "type": "1", "csrf": token},
        ),
        (
            "form: vc dynamic_like",
            "https://api.vc.bilibili.com/dynamic_svr/v1/dynamic_svr/dynamic_like",
            {"dyn_id": dyn_id, "up": "1", "csrf": token},
        ),
        (
            "form: x/dynamic/feed/dyn/thumb (dyn_id,up)",
            "https://api.bilibili.com/x/dynamic/feed/dyn/thumb",
            {"dyn_id": dyn_id, "up": "1", "csrf": token},
        ),
        (
            "form: x/dynamic/feed/dyn/thumb (dyn_id_str,up,uid)",
            "https://api.bilibili.com/x/dynamic/feed/dyn/thumb",
            {"dyn_id_str": dyn_id, "up": "1", "uid": "", "csrf": token},
        ),
    ]

    for label, url, form in candidates:
        try:
            raw = post(url, form)
            data = json.loads(raw) if isinstance(raw, str) else raw
            print(f"[{label}] code={data.get('code')} msg={data.get('message')}")
        except Exception as exc:  # noqa: BLE001
            print(f"[{label}] EXC {exc}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
