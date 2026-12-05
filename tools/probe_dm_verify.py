"""核对 App 发出的弹幕是否真的进了 B 站，然后撤回。

用法：python tools/probe_dm_verify.py "openbili-hello-1"
"""

import sys
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, csrf, get  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0 Safari/537.36"


def http_post(url: str, fields: dict, referer: str) -> dict:
    import json

    request = urllib.request.Request(
        url,
        data=urllib.parse.urlencode(fields).encode(),
        method="POST",
        headers={
            "User-Agent": UA,
            "Referer": referer,
            "Origin": "https://www.bilibili.com",
            "Content-Type": "application/x-www-form-urlencoded",
            "Cookie": cookies(),
        },
    )
    with urllib.request.urlopen(request, timeout=20) as response:
        return json.loads(response.read().decode("utf-8", "replace"))


def main() -> int:
    text = sys.argv[1] if len(sys.argv) > 1 else "openbili-hello-1"
    search = get(
        "https://api.bilibili.com/x/web-interface/search/type"
        f"?search_type=video&keyword={urllib.parse.quote('影视飓风1800万粉丝')}"
    )
    results = ((search.get("data") or {}).get("result") or [])
    print("search code:", search.get("code"), "hits:", len(results))
    if not results:
        return 1
    bvid = results[0].get("bvid")
    print("bvid:", bvid, results[0].get("title", "")[:24])

    view = get(f"https://api.bilibili.com/x/web-interface/view?bvid={bvid}")
    data = view.get("data") or {}
    cid = data.get("cid")
    print("cid:", cid)

    request = urllib.request.Request(
        f"https://api.bilibili.com/x/v1/dm/list.so?oid={cid}",
        headers={"User-Agent": UA, "Referer": f"https://www.bilibili.com/video/{bvid}"},
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        xml = response.read().decode("utf-8", "replace")
    found = text in xml
    print("found on server:", found)
    if not found:
        return 0

    # 从 XML 里抠出 dmid
    import re

    match = re.search(r'<d p="[^"]*">' + re.escape(text) + "</d>", xml)
    dmid = ""
    if match:
        for entry in re.findall(r"<d p=\"([^\"]*)\">", xml):
            pass
        # 逐条扫描更稳
        for d, p in re.findall(r'<d p="([^"]*)">(.*?)</d>', xml):
            if p == text:
                dmid = d.split(",")[7] if len(d.split(",")) > 7 else ""
                break
    print("dmid from xml:", dmid)
    if dmid:
        result = http_post(
            "https://api.bilibili.com/x/v2/dm/recall",
            {"dmid": dmid, "cid": str(cid), "type": "1", "csrf": csrf()},
            f"https://www.bilibili.com/video/{bvid}",
        )
        print("recall ->", result.get("code"), result.get("message"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
