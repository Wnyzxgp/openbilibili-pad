"""验证动态点赞/取消的正确参数，并保证结束时恢复原状。

用法：python tools/probe_dyn_thumb3.py
"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, csrf, get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"
)


def post_json(url: str, payload: dict) -> dict:
    body = json.dumps(payload).encode()
    request = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "User-Agent": UA,
            "Referer": "https://t.bilibili.com/",
            "Origin": "https://t.bilibili.com",
            "Content-Type": "application/json",
            "Cookie": cookies(),
        },
    )
    with urllib.request.urlopen(request, timeout=20) as response:
        return json.loads(response.read().decode("utf-8", "replace"))


def dyn_state(dyn_id: str) -> dict:
    raw = get(f"https://api.bilibili.com/x/polymer/web-dynamic/v1/detail?id={dyn_id}")
    data = json.loads(raw) if isinstance(raw, str) else raw
    item = (data.get("data") or {}).get("item") or {}
    modules = item.get("modules") or {}
    stat = modules.get("module_stat") or {}
    like = stat.get("like") or {}
    return {"code": data.get("code"), "liked": like.get("status"), "count": like.get("count")}


def main() -> int:
    raw = get("https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=video")
    data = json.loads(raw) if isinstance(raw, str) else raw
    items = (data.get("data") or {}).get("items") or []
    dyn_id = next((i.get("id_str") for i in items if i.get("id_str")), "")
    if not dyn_id:
        print("no dyn id")
        return 1
    print("dyn_id:", dyn_id)
    token = csrf()
    url = f"https://api.bilibili.com/x/dynamic/feed/dyn/thumb?csrf={token}"

    before = dyn_state(dyn_id)
    print("before:", before)

    liked = post_json(url, {"dyn_id_str": dyn_id, "up": 1})
    print("like  ->", liked.get("code"), liked.get("message"))
    after_like = dyn_state(dyn_id)
    print("state:", after_like)

    # up=0 还是 2 表示取消？先试 0，若无效再试 2
    for up in (0, 2):
        if dyn_state(dyn_id)["liked"] != 1:
            break
        result = post_json(url, {"dyn_id_str": dyn_id, "up": up})
        state = dyn_state(dyn_id)
        print(f"cancel up={up} -> code={result.get('code')} {result.get('message')} state={state}")
        if state["liked"] != 1:
            break

    final = dyn_state(dyn_id)
    print("final:", final)
    if before.get("liked") == 1 and final.get("liked") != 1:
        post_json(url, {"dyn_id_str": dyn_id, "up": 1})
        print("restored like:", dyn_state(dyn_id))
    return 0


if __name__ == "__main__":
    sys.exit(main())
