"""探查 PlayViewUnite 的 playArcConf（field 2）里有没有倍速档位。

KPlayViewUniteReply 字段号（反编译 @ProtoNumber）：
  1 vodInfo / 2 playArcConf / 3 playDeviceConf / 4 event / 5 supplement / 6 playArc
用法：python tools/probe_speed_conf.py
"""

import struct
import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f  # noqa: E402
from probe_grpc_quality import fields  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"
MID = "97243353"


def metadata(key: str) -> list[tuple[str, bytes]]:
    meta = (
        f(1, 2, key)
        + f(2, 2, "android")
        + f(3, 2, "phone")
        + f(4, 0, 7800300)
        + f(5, 2, "bili")
        + f(6, 2, "0")
        + f(7, 2, "android")
    )
    dev = (
        f(1, 0, 1)
        + f(2, 0, 7800300)
        + f(4, 2, "android")
        + f(5, 2, "android")
        + f(6, 2, "vivo")
        + f(7, 2, "iPA2451")
        + f(8, 2, "14")
    )
    return [
        ("x-bili-metadata-bin", meta),
        ("x-bili-device-bin", dev),
        ("x-bili-aurora-zone", b"sh001"),
        ("x-bili-mid", MID.encode()),
    ]


def show(blob: bytes, name: str, depth: int = 0, max_depth: int = 5) -> None:
    pad = "  " * depth
    try:
        fs = fields(blob)
    except Exception:  # noqa: BLE001
        print(f"{pad}{name}: <raw {len(blob)}B> {blob[:40]!r}")
        return
    for num, values in sorted(fs.items()):
        for v in values:
            if isinstance(v, (bytes, bytearray)):
                text = None
                try:
                    s = bytes(v).decode("utf-8")
                    if s.isprintable() and len(s) < 60:
                        text = s
                except UnicodeDecodeError:
                    pass
                if text is not None:
                    print(f"{pad}{name}[{num}] str={text!r}")
                elif depth < max_depth:
                    print(f"{pad}{name}[{num}] msg/{len(v)}B")
                    show(v, f"{name}.{num}", depth + 1, max_depth)
                else:
                    print(f"{pad}{name}[{num}] blob/{len(v)}B {bytes(v)[:24]!r}")
            else:
                print(f"{pad}{name}[{num}] int={v}")


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.app.playerunite.v1.Player/PlayViewUnite",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    aid, cid = 117602311476853, 43538251892
    vod = (
        f(1, 0, aid)
        + f(2, 0, cid)
        + f(3, 0, 80)
        + f(4, 0, 0)
        + f(5, 0, 4048)
        + f(8, 0, 1)
    )
    response, _ = method.with_call(
        f(1, 2, vod) + f(3, 0, 1), metadata=metadata(key), timeout=20
    )
    print("reply bytes:", len(response))
    fs = fields(response)
    print("top-level fields:", sorted(fs.keys()))
    conf = fs.get(2, [])
    print("playArcConf entries:", len(conf))
    for i, blob in enumerate(conf):
        if isinstance(blob, (bytes, bytearray)):
            print(f"--- playArcConf[{i}] {len(blob)}B")
            show(blob, f"conf{i}", 1, 6)
    return 0


if __name__ == "__main__":
    sys.exit(main())
