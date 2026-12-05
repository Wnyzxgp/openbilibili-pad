"""打印 PlayViewUnite 里清晰度条目的完整字段，用于写 Kotlin 解析。

用法：python tools/probe_grpc_quality.py [aid] [cid]
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f, metadata  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def read_varint(data: bytes, pos: int):
    value = 0
    shift = 0
    while True:
        byte = data[pos]
        pos += 1
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, pos
        shift += 7


def fields(data: bytes) -> dict:
    """把一层 protobuf 解成 {字段号: [值...]}，wire=2 的值是 bytes。"""
    out: dict = {}
    pos = 0
    while pos < len(data):
        try:
            key, pos = read_varint(data, pos)
        except IndexError:
            break
        field_no, wire = key >> 3, key & 7
        if wire == 0:
            try:
                value, pos = read_varint(data, pos)
            except IndexError:
                break
            out.setdefault(field_no, []).append(value)
        elif wire == 2:
            try:
                length, pos = read_varint(data, pos)
            except IndexError:
                break
            out.setdefault(field_no, []).append(data[pos:pos + length])
            pos += length
        elif wire == 5:
            pos += 4
        elif wire == 1:
            pos += 8
        else:
            break
    return out


def as_text(value: bytes) -> str:
    try:
        decoded = value.decode("utf-8")
        return decoded if decoded.isprintable() else ""
    except UnicodeDecodeError:
        return ""


def main() -> int:
    aid = int(sys.argv[1]) if len(sys.argv) > 1 else 80433022
    cid = int(sys.argv[2]) if len(sys.argv) > 2 else 137649199
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.app.playerunite.v1.Player/PlayViewUnite",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    vod = f(1, 0, aid) + f(2, 0, cid)
    response, _ = method.with_call(f(1, 2, vod) + f(3, 0, 1), metadata=metadata(), timeout=20)
    print("bytes:", len(response))

    top = fields(response)
    print("top fields:", sorted(top.keys()))
    container = top.get(1, [b""])[0]
    inner = fields(container)
    print("1.* fields:", sorted(inner.keys()))

    for group_no in sorted(inner.keys()):
        for blob in inner[group_no]:
            if not isinstance(blob, (bytes, bytearray)):
                continue
            sub = fields(blob)
            if not sub:
                continue
            for item_no, items in sub.items():
                for item in items:
                    entry = fields(item)
                    texts = [as_text(v) for k, vals in entry.items() for v in vals if isinstance(v, bytes)]
                    texts = [t for t in texts if t]
                    if any("P" in t for t in texts) or entry.get(1):
                        print(f"  1.{group_no}.{item_no}: fields={sorted(entry.keys())}")
                        print(f"      values={ {k: (texts if k in (2,3,11,12) else v) for k, v in entry.items() if k in (1,2,3,11,12) } }")
                        print(f"      texts={texts}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
