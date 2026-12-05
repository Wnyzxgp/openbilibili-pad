"""PlayViewUnite 完整参数 + access_key：验证能否拿到 1080P。

VideoVod 字段号（来自反编译 KVideoVod 的 @ProtoNumber）：
  aid=1 cid=2 qn=3 fnver=4 fnval=5 fourk=8

用法：python tools/probe_grpc_quality2.py
"""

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
    headers = [
        ("x-bili-metadata-bin", meta),
        ("x-bili-device-bin", dev),
        ("x-bili-aurora-zone", b"sh001"),
        ("x-bili-mid", MID.encode()),
    ]
    return headers


def qualities(response: bytes) -> list[tuple[int, str]]:
    out: list[tuple[int, str]] = []
    inner = fields(response).get(1, [b""])[0]
    if not isinstance(inner, (bytes, bytearray)):
        return out
    for blob in fields(inner).get(5, []):
        if not isinstance(blob, (bytes, bytearray)):
            continue
        for entry_blob in fields(blob).get(1, []):
            entry = fields(entry_blob)
            if 1 in entry and 3 in entry:
                desc = entry[3][0]
                out.append(
                    (entry[1][0], desc.decode("utf-8", "replace") if isinstance(desc, bytes) else "")
                )
    return out


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.app.playerunite.v1.Player/PlayViewUnite",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    aid, cid = 117602311476853, 43538251892

    combos = [
        ("基础", f(1, 0, aid) + f(2, 0, cid)),
        ("qn80+fnval4048+fourk", f(1, 0, aid) + f(2, 0, cid) + f(3, 0, 80) + f(4, 0, 0) + f(5, 0, 4048) + f(8, 0, 1)),
        ("qn120+fnval4048+fourk", f(1, 0, aid) + f(2, 0, cid) + f(3, 0, 120) + f(4, 0, 0) + f(5, 0, 4048) + f(8, 0, 1)),
        ("qn80+fnval4048 (no fourk)", f(1, 0, aid) + f(2, 0, cid) + f(3, 0, 80) + f(4, 0, 0) + f(5, 0, 4048)),
    ]

    for label, vod in combos:
        try:
            response, _ = method.with_call(
                f(1, 2, vod) + f(3, 0, 1), metadata=metadata(key), timeout=20
            )
            print(f"[{label}] bytes={len(response)} qualities={qualities(response)}")
        except grpc.RpcError as exc:
            print(f"[{label}] ERR {exc.code()} {str(exc.details())[:60]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
