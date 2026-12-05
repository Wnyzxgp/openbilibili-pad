"""在多个弹幕分段里找刚发的弹幕（seg.so 分段接口）。

用法：python tools/probe_dm_seg.py <cid> <text> [bvid]
"""

import sys
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0 Safari/537.36"


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: probe_dm_seg.py <cid> <text> [bvid]")
        return 2
    cid, text = sys.argv[1], sys.argv[2]
    bvid = sys.argv[3] if len(sys.argv) > 3 else "BV1kZWX62ENY"
    referer = f"https://www.bilibili.com/video/{bvid}"
    for index in range(1, 6):
        url = (
            "https://api.bilibili.com/x/v2/dm/web/seg.so"
            f"?type=1&oid={cid}&segment_index={index}"
        )
        request = urllib.request.Request(
            url,
            headers={"User-Agent": UA, "Referer": referer, "Cookie": cookies()},
        )
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                body = response.read()
        except Exception as exc:  # noqa: BLE001
            print(f"seg {index}: {exc}")
            continue
        # protobuf 里字符串是 length-delimited，直接按 bytes 找
        hit = text.encode("utf-8") in body
        print(f"seg {index}: {len(body)} bytes hit={hit}")
        if hit:
            return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
