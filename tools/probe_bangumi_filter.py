"""探测番剧索引的筛选条件与筛选查询参数。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402


def get(url, referer="https://www.bilibili.com/anime/"):
    req = urllib.request.Request(
        url,
        headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES},
    )
    return json.loads(urllib.request.urlopen(req, timeout=10).read())


print("== condition 各种参数 ==")
for q in ("season_type=1", "season_type=1&type=1", "type=1", "season_type=1&type=1&web_location=333.1387"):
    try:
        r = get(f"https://api.bilibili.com/pgc/season/index/condition?{q}")
        d = r.get("data")
        keys = list(d.keys())[:8] if isinstance(d, dict) else type(d).__name__
        print(f"  {q:50s} -> {r.get('code')} {keys}")
    except Exception as e:
        print(f"  {q:50s} -> err {e}")

print("\n== index/result 直接查（带筛选参数） ==")
base = "https://api.bilibili.com/pgc/season/index/result"
params = (
    "?st=1&order=3&season_version=-1&spoken_language_type=-1&area=-1&is_finish=-1"
    "&copyright=-1&season_status=-1&season_month=-1&year=-1&style_id=-1&sort=0"
    "&page=1&season_type=1&pagesize=20&type=1"
)
r = get(base + params)
d = r.get("data") or {}
print("code:", r.get("code"), "message:", r.get("message"))
print("keys:", list(d.keys())[:10] if isinstance(d, dict) else type(d).__name__)
lst = d.get("list") or []
print("list:", len(lst), "total:", d.get("total"))
if lst:
    it = lst[0]
    print("item keys:", sorted(it.keys())[:15])
    print("  title:", it.get("title"), "season_id:", it.get("season_id"), "badge:", it.get("badge"))
