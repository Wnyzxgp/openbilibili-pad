"""对比评论接口 mode=2（时间）/ mode=3（热度）的实际返回顺序。

用法：python tools/probe_comment_mode.py <aid>
"""

import json
import sys
import urllib.parse

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def fetch(aid: int, mode: int) -> list[tuple[str, int, int]]:
    params = {
        "type": "1",
        "oid": str(aid),
        "pn": "1",
        "ps": "10",
        "mode": str(mode),
        "plat": "1",
        "web_location": "1315875",
    }
    url = "https://api.bilibili.com/x/v2/reply/main?" + urllib.parse.urlencode(params)
    payload = get(url)
    data = payload.get("data") or {}
    rows = []
    for reply in data.get("replies") or []:
        rows.append(
            (
                reply.get("member", {}).get("uname", "?"),
                reply.get("like", 0),
                reply.get("ctime", 0),
            )
        )
    return rows


def main() -> int:
    aid = int(sys.argv[1]) if len(sys.argv) > 1 else 80433022
    for mode in (2, 3):
        rows = fetch(aid, mode)
        label = "时间" if mode == 2 else "热度"
        print(f"--- mode={mode} ({label}) 共 {len(rows)} 条 ---")
        for name, like, ctime in rows[:5]:
            print(f"  {name}  like={like}  ctime={ctime}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
