"""探测动态流接口。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402


def get(url):
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": UA,
            "Referer": "https://t.bilibili.com/",
            "Origin": "https://t.bilibili.com",
            "Cookie": COOKIES,
        },
    )
    return json.loads(urllib.request.urlopen(req, timeout=10).read())


urls = [
    "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?type=all&page=1",
    "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all?timezone_offset=-480&type=all&page=1&features=itemOpusStyle",
]
for u in urls:
    try:
        r = get(u)
        d = r.get("data") or {}
        items = d.get("items") or []
        print("code:", r.get("code"), "items:", len(items), "has_more:", d.get("has_more"))
        if items:
            it = items[0]
            print("  id:", it.get("id_str"), "type:", it.get("type"))
            mods = it.get("modules") or {}
            print("  modules:", list(mods.keys()))
            author = (mods.get("module_author") or {})
            print("  author:", author.get("name"), author.get("pub_time"))
            dyn = (mods.get("module_dynamic") or {})
            print("  dynamic keys:", list(dyn.keys()))
            desc = dyn.get("desc") or {}
            print("  desc text:", str(desc.get("text"))[:50])
            major = dyn.get("major") or {}
            print("  major type:", major.get("type"), "keys:", list(major.keys())[:6])
            if major.get("type") == "MAJOR_TYPE_ARCHIVE":
                arc = major.get("archive") or {}
                print("   archive:", arc.get("bvid"), str(arc.get("title"))[:24])
        break
    except Exception as exc:  # noqa: BLE001
        print("err:", exc)
