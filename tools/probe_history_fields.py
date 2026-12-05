"""探测：1) PGC playurl 是否带 aid  2) 历史记录字段结构"""

import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import get  # noqa: E402

EP_ID = 826497
CID = 1602741036

play = get(
    "https://api.bilibili.com/pgc/player/web/playurl"
    f"?ep_id={EP_ID}&cid={CID}&qn=80&fnval=16&fnver=0&fourk=1"
)
print("pgc playurl code:", play.get("code"), play.get("message"))
result = play.get("result") or {}
print("result keys:", sorted(result.keys())[:25])
for key in ("aid", "bvid", "cid", "ep_id", "season_id", "duration"):
    if key in result:
        print(f"  {key} = {result[key]}")

history = get("https://api.bilibili.com/x/v2/history?pn=1&ps=5")
data = history.get("data")
print("\nhistory code:", history.get("code"), "type:", type(data).__name__, "count:", len(data or []))
if isinstance(data, list) and data:
    item = data[0]
    print("item keys:", sorted(item.keys()))
    for key in ("title", "bvid", "aid", "cid", "progress", "duration", "author_name", "pic", "videos"):
        print(f"  {key} = {str(item.get(key))[:60]}")
