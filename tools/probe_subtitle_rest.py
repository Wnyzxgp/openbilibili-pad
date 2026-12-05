"""验证字幕 REST 路径：x/player/v2 的 subtitle 列表 + 字幕 JSON 拉取。

用法：python tools/probe_subtitle_rest.py [bvid]
"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0 Safari/537.36"


def main() -> int:
    bvid = sys.argv[1] if len(sys.argv) > 1 else "BV1kZWX62ENY"
    view = get(f"https://api.bilibili.com/x/web-interface/view?bvid={bvid}")
    data = view.get("data") or {}
    aid, cid = data.get("aid"), data.get("cid")
    print("aid:", aid, "cid:", cid)

    player = get(
        f"https://api.bilibili.com/x/player/v2?aid={aid}&cid={cid}&bvid={bvid}"
    )
    print("player/v2 code:", player.get("code"), player.get("message"))
    subtitle = (player.get("data") or {}).get("subtitle") or {}
    items = subtitle.get("subtitles") or []
    print("subtitle items:", len(items))
    for item in items[:5]:
        print("  -", item.get("lan"), item.get("lan_doc"), item.get("subtitle_url"))

    if not items:
        return 0

    url = items[0].get("subtitle_url") or ""
    if url.startswith("//"):
        url = "https:" + url
    request = urllib.request.Request(
        url,
        headers={"User-Agent": UA, "Referer": f"https://www.bilibili.com/video/{bvid}"},
    )
    with urllib.request.urlopen(request, timeout=20) as response:
        body = response.read().decode("utf-8", "replace")
    payload = json.loads(body)
    entries = payload.get("body") or []
    print("body entries:", len(entries))
    for entry in entries[:3]:
        print("   ", entry.get("from"), "->", entry.get("to"), entry.get("content", "")[:30])
    return 0


if __name__ == "__main__":
    sys.exit(main())
