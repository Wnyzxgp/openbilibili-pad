"""从弹幕分段 protobuf 里找出指定文本的 dmid，并撤回。

用法：python tools/probe_dm_recall_by_text.py <cid> <text> [bvid]
"""

import json
import sys
import time
import urllib.parse
import urllib.request

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, csrf  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0 Safari/537.36"


def read_varint(data: bytes, pos: int) -> tuple[int, int]:
    value = 0
    shift = 0
    while True:
        byte = data[pos]
        pos += 1
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, pos
        shift += 7


def parse_fields(data: bytes):
    pos = 0
    while pos < len(data):
        key, pos = read_varint(data, pos)
        field, wire = key >> 3, key & 0x7
        if wire == 0:
            value, pos = read_varint(data, pos)
            yield field, wire, value
        elif wire == 2:
            length, pos = read_varint(data, pos)
            yield field, wire, data[pos:pos + length]
            pos += length
        elif wire == 5:
            pos += 4
        elif wire == 1:
            pos += 8
        else:
            return


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: probe_dm_recall_by_text.py <cid> <text> [bvid]")
        return 2
    cid, text = sys.argv[1], sys.argv[2]
    bvid = sys.argv[3] if len(sys.argv) > 3 else ""
    referer = f"https://www.bilibili.com/video/{bvid}" if bvid else "https://www.bilibili.com/"

    for index in range(1, 8):
        url = (
            "https://api.bilibili.com/x/v2/dm/web/seg.so"
            f"?type=1&oid={cid}&segment_index={index}&_={int(time.time()*1000)}"
        )
        request = urllib.request.Request(
            url, headers={"User-Agent": UA, "Referer": referer, "Cookie": cookies()}
        )
        with urllib.request.urlopen(request, timeout=20) as response:
            body = response.read()
        if text.encode() not in body:
            continue
        for field, wire, payload in parse_fields(body):
            if field != 1 or wire != 2:
                continue
            elem = {}
            for f2, w2, p2 in parse_fields(payload):
                elem.setdefault(f2, p2)
            content = elem.get(7)
            if isinstance(content, bytes) and content.decode("utf-8", "replace") == text:
                dmid = elem.get(1)
                print(
                    "segment:", index, "dmid:", dmid,
                    "mode:", elem.get(3), "size:", elem.get(4), "color:", elem.get(5),
                )
                if dmid is None:
                    return 1
                data = urllib.parse.urlencode(
                    {"dmid": str(dmid), "cid": cid, "type": "1", "csrf": csrf()}
                ).encode()
                recall = urllib.request.Request(
                    "https://api.bilibili.com/x/v2/dm/recall",
                    data=data,
                    method="POST",
                    headers={
                        "User-Agent": UA,
                        "Referer": referer,
                        "Origin": "https://www.bilibili.com",
                        "Content-Type": "application/x-www-form-urlencoded",
                        "Cookie": cookies(),
                    },
                )
                with urllib.request.urlopen(recall, timeout=20) as response:
                    result = json.loads(response.read().decode("utf-8", "replace"))
                print("recall ->", result.get("code"), result.get("message"))
                return 0
    print("not found")
    return 1


if __name__ == "__main__":
    sys.exit(main())
