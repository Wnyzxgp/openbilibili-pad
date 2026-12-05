"""查看动态流首条的点赞状态（只读）。

用法：python tools/probe_dyn_state.py
"""

import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    data = get("https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=all&page=1")
    items = (data.get("data") or {}).get("items") or []
    for item in items[:3]:
        stat = ((item.get("modules") or {}).get("module_stat") or {}).get("like") or {}
        author = ((item.get("modules") or {}).get("module_author") or {}).get("name")
        print(
            f"id={item.get('id_str')} author={author} "
            f"liked={stat.get('status')} count={stat.get('count')}"
        )
    return 0


if __name__ == "__main__":
    sys.exit(main())
