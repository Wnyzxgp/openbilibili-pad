"""核对 App 里的 aid/cid 与 videoshot 返回。

用法：python tools/probe_videoshot_cid.py <aid> <cid>
"""

import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: probe_videoshot_cid.py <aid> <cid>")
        return 2
    aid, cid = sys.argv[1], sys.argv[2]
    url = f"https://api.bilibili.com/x/player/videoshot?aid={aid}&cid={cid}&index=1"
    shot = get(url)
    print("code:", shot.get("code"), "message:", shot.get("message"))
    data = shot.get("data") or {}
    print(
        "images:", len(data.get("image") or []),
        "grid:", data.get("img_x_len"), "x", data.get("img_y_len"),
        "cell:", data.get("img_x_size"), "x", data.get("img_y_size"),
        "index:", len(data.get("index") or []),
    )
    print("first image:", (data.get("image") or [None])[0])
    print("index head:", (data.get("index") or [])[:12])
    return 0


if __name__ == "__main__":
    sys.exit(main())
