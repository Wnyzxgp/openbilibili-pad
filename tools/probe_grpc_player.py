"""试调 PlayViewUnite / SubtitleView 两个 gRPC 接口（匿名）。

用法：python tools/probe_grpc_player.py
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


def top_fields(data: bytes, limit: int = 20) -> list[str]:
    out: list[str] = []
    pos = 0
    while pos < len(data) and len(out) < limit:
        try:
            key, pos = read_varint(data, pos)
        except IndexError:
            break
        field_no, wire = key >> 3, key & 7
        if wire == 0:
            value, pos = read_varint(data, pos)
            out.append(f"{field_no}(v)={value}")
        elif wire == 2:
            length, pos = read_varint(data, pos)
            chunk = data[pos:pos + length]
            pos += length
            text = ""
            if 0 < len(chunk) < 120:
                try:
                    decoded = chunk.decode("utf-8")
                    if decoded.isprintable():
                        text = f" {decoded!r}"
                except UnicodeDecodeError:
                    pass
            out.append(f"{field_no}(len={length}){text}")
        elif wire == 5:
            pos += 4
        elif wire == 1:
            pos += 8
        else:
            break
    return out


def metadata() -> list[tuple[str, bytes]]:
    return [
        ("x-bili-metadata-bin", f(2, 2, "android") + f(6, 2, cookie_value("buvid3") or "0")),
        ("x-bili-device-bin", f(1, 0, 1) + f(4, 2, "android") + f(6, 2, "vivo")),
        ("x-bili-aurora-zone", b"sh001"),
    ]


def call(channel, path: str, payload: bytes) -> tuple[int, bytes]:
    method = channel.unary_unary(
        path,
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    try:
        response, call_obj = method.with_call(payload, metadata=metadata(), timeout=20)
        print(f"  OK bytes={len(response)}")
        print("  fields:", ", ".join(top_fields(response)))
        return len(response), response
    except grpc.RpcError as exc:
        print(f"  ERR {exc.code()} {str(exc.details())[:120]}")
        return 0, b""


def main() -> int:
    channel = grpc.secure_channel(TARGET, grpc.ssl_channel_credentials())
    aid, cid = 80433022, 137649199

    print("[1] PlayViewUnite（播放元数据/清晰度）")
    vod = f(1, 0, aid) + f(2, 0, cid)
    request = f(1, 2, vod) + f(3, 0, 1)
    call(channel, "/bilibili.app.playerunite.v1.Player/PlayViewUnite", request)

    print("[2] SubtitleView（字幕列表）")
    sub_req = f(1, 0, aid) + f(2, 0, cid)
    call(channel, "/bilibili.app.subtitle.v1.Subtitle/SubtitleView", sub_req)

    print("[3] View（viewunite 视频信息）")
    view_req = f(1, 0, aid)
    call(channel, "/bilibili.app.viewunite.v1.View/View", view_req)
    return 0


if __name__ == "__main__":
    sys.exit(main())
