"""探测 B 站 videoshot（进度条预览雪碧图）接口是否可用。

用法：python tools/probe_videoshot.py BV1xx411c7mD
无副作用，只读接口。
"""

import json
import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    bvid = sys.argv[1] if len(sys.argv) > 1 else "BV1GJ411x7h7"
    view = get(f"https://api.bilibili.com/x/web-interface/view?bvid={bvid}")
    print("view code:", view.get("code"), view.get("message"))
    data = view.get("data") or {}
    if not data:
        return 1
    aid, cid = data["aid"], data["cid"]
    print(f"aid={aid} cid={cid} title={data['title'][:24]}")

    shot = (
        get(f"https://api.bilibili.com/x/player/videoshot?aid={aid}&cid={cid}&index=1")
    )
    print("videoshot code:", shot.get("code"), shot.get("message"))
    body = shot.get("data") or {}
    keys = ("pvdata", "img_x_len", "img_y_len", "img_x_size", "img_y_size")
    print({k: body.get(k) for k in keys})
    images = body.get("image") or []
    print("sprite count:", len(images))
    if images:
        print("first:", images[0])
    indexes = body.get("index") or []
    print("index entries:", len(indexes), indexes[:5])
    return 0


if __name__ == "__main__":
    sys.exit(main())
