"""探测稍后再看接口：列表 / 添加 / 删除。"""

import json
import sys
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES, csrf  # noqa: E402

AID = 117602311476853


def get(url, referer="https://www.bilibili.com/"):
    req = urllib.request.Request(
        url, headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES}
    )
    return json.loads(urllib.request.urlopen(req, timeout=10).read())


def post(url, form, referer="https://www.bilibili.com/"):
    data = urllib.parse.urlencode(form).encode()
    req = urllib.request.Request(
        url,
        data=data,
        headers={
            "User-Agent": UA,
            "Referer": referer,
            "Cookie": COOKIES,
            "Content-Type": "application/x-www-form-urlencoded",
        },
    )
    return json.loads(urllib.request.urlopen(req, timeout=10).read())


r = get("https://api.bilibili.com/x/v2/history/toview")
d = r.get("data") or {}
lst = d.get("list") or []
print("toview code:", r.get("code"), "count:", d.get("count"), "list:", len(lst))
if lst:
    it = lst[0]
    print("item keys:", sorted(it.keys())[:18])
    for k in ("aid", "bvid", "title", "pic", "duration", "progress", "owner", "add_at"):
        v = it.get(k)
        if isinstance(v, dict):
            v = list(v.keys())
        print(f"  {k} = {str(v)[:70]}")

print("\n--- add ---")
a = post("https://api.bilibili.com/x/v2/history/toview/add", {"aid": AID, "csrf": csrf()})
print("add:", a.get("code"), a.get("message"))
r2 = get("https://api.bilibili.com/x/v2/history/toview")
print("count after add:", (r2.get("data") or {}).get("count"))

print("\n--- del ---")
dl = post("https://api.bilibili.com/x/v2/history/toview/del", {"aid": AID, "csrf": csrf()})
print("del:", dl.get("code"), dl.get("message"))
r3 = get("https://api.bilibili.com/x/v2/history/toview")
print("count after del:", (r3.get("data") or {}).get("count"))
