"""探测 UP 主页的合集/系列与投稿排序接口。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402

MID = 946974


def get(url, referer=f"https://space.bilibili.com/{MID}/video"):
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES}
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=10).read())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


print("== seasons_series_list ==")
r = get(
    f"https://api.bilibili.com/x/polymer/web-space/seasons_series_list?mid={MID}&page_num=1&page_size=20"
)
print("code:", r.get("code"), "msg:", str(r.get("message"))[:40])
d = r.get("data") or {}
print("keys:", list(d.keys())[:6])
il = d.get("items_lists") or {}
print("items_lists keys:", list(il.keys()))
for key in ("seasons_list", "series_list"):
    lst = il.get(key) or []
    print(f"{key}: {len(lst)}")
    for it in lst[:3]:
        meta = it.get("meta") or {}
        print("   ", meta.get("season_id") or meta.get("series_id"), meta.get("name"), "count:", meta.get("total"))
        if it.get("archives"):
            a = it["archives"][0]
            print("      first archive:", a.get("bvid"), str(a.get("title"))[:20])

print("\n== seasons_archives_list（用第一个合集） ==")
seasons = ((d.get("items_lists") or {}).get("seasons_list") or [])
if seasons:
    sid = (seasons[0].get("meta") or {}).get("season_id")
    r2 = get(
        f"https://api.bilibili.com/x/polymer/web-space/seasons_archives_list?mid={MID}&season_id={sid}&sort_reverse=false&page_num=1&page_size=10",
        referer=f"https://space.bilibili.com/{MID}/channel/collectiondetail?sid={sid}",
    )
    print("code:", r2.get("code"), "msg:", str(r2.get("message"))[:40])
    d2 = r2.get("data") or {}
    print("keys:", list(d2.keys())[:8])
    archives = d2.get("archives") or []
    print("archives:", len(archives), "meta keys:", list((d2.get("meta") or {}).keys())[:6])
    if archives:
        a = archives[0]
        print("  ", a.get("bvid"), str(a.get("title"))[:24])
