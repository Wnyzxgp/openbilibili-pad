"""用更完整的 moss 元数据 + access_key 再试 PlayViewUnite，看是否能拿到 1080P。

用法：python tools/probe_accesskey2.py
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


def metadata(key: str, with_mid: bool) -> list[tuple[str, bytes]]:
    meta = (
        f(1, 2, key)
        + f(2, 2, "android")
        + f(3, 2, "phone")
        + f(4, 0, 7800300)
        + f(5, 2, "bili")
        + f(6, 2, "0")
        + f(7, 2, "android")
    )
    if with_mid:
        meta += f(8, 0, int(MID))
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
    ]
    if with_mid:
        headers.append(("x-bili-mid", MID.encode()))
    return headers


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.app.playerunite.v1.Player/PlayViewUnite",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    vod = f(1, 0, 80433022) + f(2, 0, 137649199)
    request = f(1, 2, vod) + f(3, 0, 1)

    for with_mid in (False, True):
        label = "with_mid" if with_mid else "no_mid"
        try:
            response, _ = method.with_call(
                request, metadata=metadata(key, with_mid), timeout=20
            )
            qualities = []
            inner = fields(response).get(1, [b""])[0]
            for blob in fields(inner).get(5, []):
                for entry_blob in fields(blob).get(1, []):
                    entry = fields(entry_blob)
                    if 1 in entry and 3 in entry:
                        qualities.append(
                            (entry[1][0], entry[3][0].decode("utf-8", "replace"))
                        )
            print(f"[{label}] bytes={len(response)} qualities={qualities}")
        except grpc.RpcError as exc:
            print(f"[{label}] ERR {exc.code()} {str(exc.details())[:80]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
