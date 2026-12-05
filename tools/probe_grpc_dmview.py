"""解析 DmView 的 gRPC 响应：看能否拿到 post_panel（原生发送面板配置）。

用法：python tools/probe_grpc_dmview.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookie_value  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

TARGET = "grpc.biliapi.net:443"


def varint(value: int) -> bytes:
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def f(field_no: int, wire: int, payload) -> bytes:
    key = varint((field_no << 3) | wire)
    if wire == 0:
        return key + varint(int(payload))
    data = payload.encode() if isinstance(payload, str) else payload
    return key + varint(len(data)) + data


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


def walk(data: bytes, depth: int = 0, prefix: str = ""):
    pos = 0
    while pos < len(data):
        try:
            key, pos = read_varint(data, pos)
        except IndexError:
            return
        field_no, wire = key >> 3, key & 7
        label = f"{prefix}{field_no}"
        if wire == 0:
            value, pos = read_varint(data, pos)
            if depth <= 1:
                print("  " * depth + f"{label}(varint)={value}")
        elif wire == 2:
            length, pos = read_varint(data, pos)
            chunk = data[pos:pos + length]
            pos += length
            text = ""
            if len(chunk) < 200:
                try:
                    decoded = chunk.decode("utf-8")
                    if decoded.isprintable():
                        text = f" text={decoded!r}"
                except UnicodeDecodeError:
                    pass
            if depth <= 1:
                print("  " * depth + f"{label}(len={length}){text}")
            if depth < 2 and not text:
                walk(chunk, depth + 1, label + ".")
        elif wire == 5:
            pos += 4
        elif wire == 1:
            pos += 8
        else:
            return


def main() -> int:
    channel = grpc.secure_channel(TARGET, grpc.ssl_channel_credentials())
    metadata = [
        ("x-bili-metadata-bin", f(2, 2, "android") + f(6, 2, cookie_value("buvid3") or "0")),
        ("x-bili-device-bin", f(1, 0, 1) + f(4, 2, "android") + f(6, 2, "vivo")),
        ("x-bili-aurora-zone", b"sh001"),
    ]
    method = channel.unary_unary(
        "/bilibili.community.service.dm.v1.DM/DmView",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    aid, cid = 80433022, 137649199
    request = f(1, 0, aid) + f(2, 0, cid) + f(3, 0, 1)
    response, _ = method.with_call(request, metadata=metadata, timeout=15)
    print("bytes:", len(response))
    print("顶层字段：")
    walk(response)
    print("是否含 post_panel 文字线索：")
    for token in ("发个弹幕", "弹幕", "post", "panel"):
        print(f"  {token!r}: {token.encode() in response or token.encode('utf-16-le') in response}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
