"""递归探查 PlayViewUnite 响应，找出清晰度/音质相关的字段路径。

用法：python tools/probe_grpc_playview.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f, metadata  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEYWORDS = ("1080", "720", "480", "HDR", "杜比", "高清", "超清", "蓝光", "音质", "画质", "dash")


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


def walk(data: bytes, path: str = "", depth: int = 0, max_depth: int = 4):
    pos = 0
    while pos < len(data):
        try:
            key, pos = read_varint(data, pos)
        except IndexError:
            return
        field_no, wire = key >> 3, key & 7
        here = f"{path}.{field_no}" if path else str(field_no)
        if wire == 0:
            try:
                value, pos = read_varint(data, pos)
            except IndexError:
                return
        elif wire == 2:
            try:
                length, pos = read_varint(data, pos)
            except IndexError:
                return
            chunk = data[pos:pos + length]
            pos += length
            text = None
            if 0 < len(chunk) < 200:
                try:
                    decoded = chunk.decode("utf-8")
                    if decoded.isprintable():
                        text = decoded
                except UnicodeDecodeError:
                    text = None
            if text:
                hit = next((k for k in KEYWORDS if k in text), None)
                if hit:
                    print(f"{here} (len={len(chunk)}) [{hit}] {text!r}")
            elif depth < max_depth:
                walk(chunk, here, depth + 1, max_depth)
        elif wire == 5:
            pos += 4
        elif wire == 1:
            pos += 8
        else:
            return


def main() -> int:
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.app.playerunite.v1.Player/PlayViewUnite",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    aid, cid = 80433022, 137649199
    vod = f(1, 0, aid) + f(2, 0, cid)
    request = f(1, 2, vod) + f(3, 0, 1)
    response, _ = method.with_call(request, metadata=metadata(), timeout=20)
    print("bytes:", len(response))
    walk(response)
    return 0


if __name__ == "__main__":
    sys.exit(main())
