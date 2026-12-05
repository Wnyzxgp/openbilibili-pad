"""探测 UP 空间的动态流与公开收藏夹。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402

MID = 946974


def get(url, referer=f"https://space.bilibili.com/{MID}/dynamic"):
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES}
    )
    try:
        return json.loads(urllib.request.urlopen(req, timeout=10).read())
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)}


print("== space dynamic ==")
r = get(f"https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/space?host_mid={MID}&page=1")
print("code:", r.get("code"), "msg:", str(r.get("message"))[:40])
d = r.get("data") or {}
print("keys:", list(d.keys())[:6])
items = d.get("items") or []
print("items:", len(items), "has_more:", d.get("has_more"))
if items:
    it = items[0]
    mods = it.get("modules") or {}
    author = mods.get("module_author") or {}
    dyn = mods.get("module_dynamic") or {}
    print("  type:", it.get("type"), "author:", author.get("name"))
    print("  desc:", str((dyn.get("desc") or {}).get("text"))[:40])
    major = dyn.get("major") or {}
    print("  major:", major.get("type"))

print("\n== 公开收藏夹 ==")
r2 = get(
    f"https://api.bilibili.com/x/v3/fav/folder/created/list?up_mid={MID}&pn=1&ps=20",
    referer=f"https://space.bilibili.com/{MID}/favlist",
)
print("code:", r2.get("code"), "msg:", str(r2.get("message"))[:40])
d2 = r2.get("data") or {}
lst = d2.get("list") or []
print("count:", d2.get("count"), "folders:", len(lst))
for f in lst[:5]:
    print("   ", f.get("id"), f.get("title"), "count:", f.get("media_count"))
