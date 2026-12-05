"""探测：消息分类 / 动态转发 / 搜索筛选 的可用接口。

用法：python tools/probe_parity_apis.py
"""

import json
import sys
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get, post  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def show(label: str, payload) -> None:
    code = payload.get("code") if isinstance(payload, dict) else "?"
    message = (payload.get("message") if isinstance(payload, dict) else "") or ""
    data = (payload.get("data") if isinstance(payload, dict) else None) or {}
    keys = list(data.keys())[:8] if isinstance(data, dict) else type(data).__name__
    print(f"[{label}] code={code} msg={message[:40]} data_keys={keys}")


def main() -> int:
    # 1) 消息分类
    show("msgfeed/at", get("https://api.bilibili.com/x/msgfeed/at"))
    show("msgfeed/sys_msg", get("https://api.bilibili.com/x/msgfeed/sys_msg"))
    show("msgfeed/sysmsg", get("https://api.bilibili.com/x/msgfeed/sysmsg"))
    show("msgfeed/like", get("https://api.bilibili.com/x/msgfeed/like"))
    show("msgfeed/reply", get("https://api.bilibili.com/x/msgfeed/reply"))

    # 2) 搜索：时长 + 分区
    base = "https://api.bilibili.com/x/web-interface/wbi/search/type?"
    for label, extra in [
        ("duration=4", "duration=4"),
        ("tids=1", "tids=1"),
        ("duration=4&tids=1", "duration=4&tids=1"),
    ]:
        q = urllib.parse.urlencode({"search_type": "video", "keyword": "影视飓风", "page": "1"})
        show("search " + label, get(base + q + "&" + extra))

    # 3) 动态转发（只探测，不实际发送）
    show(
        "repost legacy",
        post(
            "https://api.vc.bilibili.com/dynamic_repost/v1/dynamic_repost/repost",
            {"dynamic_id": "0", "content": "probe", "csrf": "invalid"},
            referer="https://t.bilibili.com/",
        ),
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
