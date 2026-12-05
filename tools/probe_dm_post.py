"""验证弹幕发送/删除接口（发一条测试弹幕，校验后立刻撤回）。

用法：python tools/probe_dm_post.py
仅用于接口验证；结束时会尝试撤回，请勿在热门视频上频繁运行。
"""

import json
import sys
import time

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import csrf, get, post  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

REFERER = "https://www.bilibili.com/"


def main() -> int:
    # 取一个视频的 cid
    view = get("https://api.bilibili.com/x/web-interface/view?bvid=BV1GJ411x7h7")
    data = view.get("data") or {}
    aid, cid = data.get("aid"), data.get("cid")
    if not aid:
        print("view failed:", view.get("code"), view.get("message"))
        return 1
    print("aid:", aid, "cid:", cid, "title:", data.get("title", "")[:20])

    token = csrf()
    msg = f"openbili-test-{int(time.time()) % 100000}"
    form = {
        "type": "1",
        "oid": str(cid),
        "msg": msg,
        "progress": "1000",
        "color": "16777215",
        "fontsize": "25",
        "pool": "0",
        "mode": "1",
        "plat": "1",
        "rnd": str(int(time.time())),
        "csrf": token,
    }
    result = post("https://api.bilibili.com/x/v2/dm/post", form, referer=REFERER)
    print("post ->", result.get("code"), result.get("message"))
    payload = result.get("data") or {}
    dmid = payload.get("dmid") or payload.get("dm_id")
    print("dmid:", dmid, "data:", payload)

    if not dmid:
        return 1

    time.sleep(2)
    # 用 XML 分段接口确认弹幕存在
    xml = ""
    try:
        import urllib.request

        req = urllib.request.Request(
            f"https://api.bilibili.com/x/v1/dm/list.so?oid={cid}",
            headers={"User-Agent": "Mozilla/5.0", "Referer": REFERER},
        )
        with urllib.request.urlopen(req, timeout=20) as resp:
            xml = resp.read().decode("utf-8", "replace")
    except Exception as exc:  # noqa: BLE001
        print("list.so failed:", exc)
    print("found in segment:", msg in xml)

    recall = post(
        "https://api.bilibili.com/x/v2/dm/recall",
        {"dmid": str(dmid), "cid": str(cid), "csrf": token},
        referer=REFERER,
    )
    print("recall ->", recall.get("code"), recall.get("message"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
