"""探测三连相关：已投币数、收藏夹列表、视频所在收藏夹。"""

import json
import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")
from probe_progress import UA, COOKIES  # noqa: E402

AID = 117602311476853
MID = 97243353


def get(url, referer="https://www.bilibili.com/"):
    req = urllib.request.Request(
        url,
        headers={"User-Agent": UA, "Referer": referer, "Cookie": COOKIES},
    )
    return json.loads(urllib.request.urlopen(req, timeout=10).read())


coins = get(f"https://api.bilibili.com/x/web-interface/archive/coins?aid={AID}")
print("coins:", coins.get("code"), coins.get("data"))

folders = get(
    f"https://api.bilibili.com/x/v3/fav/folder/created/list-all?up_mid={MID}",
    referer=f"https://space.bilibili.com/{MID}/favlist",
)
print("folders code:", folders.get("code"))
for f in (folders.get("data") or {}).get("list") or []:
    print(f"  id={f.get('id')} name={f.get('title')} count={f.get('media_count')} default={f.get('fav_state')}")

ids = get(f"https://api.bilibili.com/x/v3/fav/resource/ids?rid={AID}&type=2")
print("resource/ids:", ids.get("code"), ids.get("data"))
