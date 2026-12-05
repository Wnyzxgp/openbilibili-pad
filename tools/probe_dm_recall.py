"""撤回一条自己发的弹幕：枚举几种参数组合直到成功。

用法：python tools/probe_dm_recall.py <dmid> <cid> [bvid]
"""

import json
import sys
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, csrf  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"
)


def http(url: str, body: bytes, referer: str) -> dict:
    request = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "User-Agent": UA,
            "Referer": referer,
            "Origin": "https://www.bilibili.com",
            "Content-Type": "application/x-www-form-urlencoded",
            "Cookie": cookies(),
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return json.loads(response.read().decode("utf-8", "replace"))
    except urllib.error.HTTPError as exc:  # type: ignore[attr-defined]
        return json.loads(exc.read().decode("utf-8", "replace") or "{}")


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: probe_dm_recall.py <dmid> <cid> [bvid]")
        return 2
    dmid, cid = sys.argv[1], sys.argv[2]
    bvid = sys.argv[3] if len(sys.argv) > 3 else "BV1GJ411x7h7"
    token = csrf()
    referer = f"https://www.bilibili.com/video/{bvid}"
    url = "https://api.bilibili.com/x/v2/dm/recall"

    variants = [
        ("dmid,cid,csrf", {"dmid": dmid, "cid": cid, "csrf": token}),
        ("dmid,cid,csrf,type", {"dmid": dmid, "cid": cid, "type": "1", "csrf": token}),
        ("dmids,cid,csrf", {"dmids": dmid, "cid": cid, "csrf": token}),
        ("dmid,oid,csrf", {"dmid": dmid, "oid": cid, "csrf": token}),
        ("dmid (csrf in query)", {"dmid": dmid}),
    ]
    for label, fields in variants:
        target = url if "query" not in label else f"{url}?csrf={token}"
        result = http(target, urllib.parse.urlencode(fields).encode(), referer)
        print(f"[{label}] code={result.get('code')} msg={result.get('message')}")
        if result.get("code") == 0:
            return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
