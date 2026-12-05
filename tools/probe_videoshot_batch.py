"""批量探测 videoshot 覆盖率：用排行榜的稿件看接口成功率。

用法：python tools/probe_videoshot_batch.py
只读，无副作用。
"""

import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    rank = get("https://api.bilibili.com/x/web-interface/ranking/v2?rid=0&type=all")
    print("rank code:", rank.get("code"))
    items = (rank.get("data") or {}).get("list", [])[:5]
    for v in items:
        aid, cid = v["aid"], v["cid"]
        shot = get(f"https://api.bilibili.com/x/player/videoshot?aid={aid}&cid={cid}&index=1")
        data = shot.get("data") or {}
        images = data.get("image") or []
        print(
            f"aid={aid} code={shot.get('code')} imgs={len(images)} "
            f"grid={data.get('img_x_len')}x{data.get('img_y_len')} "
            f"cell={data.get('img_x_size')}x{data.get('img_y_size')} "
            f"idx={len(data.get('index') or [])} "
            f"pv={str(data.get('pvdata'))[:30]} | {v['title'][:16]}"
        )
    return 0


if __name__ == "__main__":
    sys.exit(main())
