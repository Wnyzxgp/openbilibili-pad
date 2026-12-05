"""探测搜索热搜词接口（只读）。

用法：python tools/probe_search_hot.py
"""

import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    for name, url in [
        ("search/default", "https://api.bilibili.com/x/web-interface/search/default"),
        ("search/square", "https://api.bilibili.com/x/web-interface/wbi/search/square?limit=10"),
        ("search/hotword", "https://api.bilibili.com/x/web-interface/search/hotword"),
    ]:
        try:
            data = get(url)
            code = data.get("code")
            payload = data.get("data") or {}
            print(f"[{name}] code={code} keys={list(payload)[:6]}")
            trending = payload.get("trending") or {}
            items = trending.get("list") or []
            for item in items[:5]:
                print("   hot:", item.get("keyword") or item.get("show_name"))
        except Exception as exc:  # noqa: BLE001
            print(f"[{name}] EXC {exc}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
