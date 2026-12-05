"""用设备里已有的 access_key 验证：1) 是否有效 2) 能否让 gRPC 拿到 1080P。

用法：python tools/probe_accesskey.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import get  # noqa: E402
from probe_grpc_player import f, top_fields  # noqa: E402
from probe_grpc_quality import fields  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"


def read_key() -> str:
    with open(KEY_FILE, encoding="ascii") as fh:
        return fh.read().strip()


def metadata(key: str) -> list[tuple[str, bytes]]:
    meta = (
        f(1, 2, key)          # access_key
        + f(2, 2, "android")  # mobi_app
        + f(3, 2, "phone")    # device
        + f(6, 2, "0")        # buvid
        + f(7, 2, "android")  # platform
    )
    dev = f(1, 0, 1) + f(4, 2, "android") + f(6, 2, "vivo") + f(7, 2, "iPA2451")
    return [
        ("x-bili-metadata-bin", meta),
        ("x-bili-device-bin", dev),
        ("x-bili-aurora-zone", b"sh001"),
    ]


def main() -> int:
    key = read_key()
    print("access_key:", key[:12] + "...")

    info = get(f"https://app.bilibili.com/x/v2/account/myinfo?access_key={key}")
    print("myinfo code:", info.get("code"), info.get("message"))
    data = info.get("data") or {}
    if data:
        print("  uname:", data.get("uname"), "mid:", data.get("mid"))

    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.app.playerunite.v1.Player/PlayViewUnite",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    vod = f(1, 0, 80433022) + f(2, 0, 137649199)
    request = f(1, 2, vod) + f(3, 0, 1)
    try:
        response, call = method.with_call(request, metadata=metadata(key), timeout=20)
        print("PlayViewUnite OK bytes:", len(response))
        inner = fields(response).get(1, [b""])[0]
        if isinstance(inner, (bytes, bytearray)):
            sub = fields(inner)
            for blob in sub.get(5, []):
                if not isinstance(blob, (bytes, bytearray)):
                    continue
                for entry_blob in fields(blob).get(1, []):
                    entry = fields(entry_blob)
                    if 1 in entry and 3 in entry:
                        desc = entry[3][0].decode("utf-8", "replace") if isinstance(entry[3][0], bytes) else ""
                        print("   qn=", entry[1][0], "desc=", desc)
    except grpc.RpcError as exc:
        print("PlayViewUnite ERR:", exc.code(), str(exc.details())[:80])
    return 0


if __name__ == "__main__":
    sys.exit(main())
