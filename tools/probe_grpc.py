"""测试能否直接调用 B 站 gRPC（grpc.biliapi.net）。

用途：论证「服务端框架/gRPC 是否可用」。
- A: 公开方法 ModeStatus（空请求）——测连通性
- B: DmView（需要登录态）——测鉴权要求
- C: 带 cookie 元数据再试 DmView

用法：python tools/probe_grpc.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import cookies, cookie_value  # noqa: E402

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


def field(field_no: int, wire: int, payload) -> bytes:
    key = varint((field_no << 3) | wire)
    if wire == 0:
        return key + varint(int(payload))
    if wire == 2:
        data = payload.encode() if isinstance(payload, str) else payload
        return key + varint(len(data)) + data
    raise ValueError(wire)


def metadata_blob() -> bytes:
    """bilibili.metadata.Metadata 的近似编码：mobi_app/device/platform/buid。"""
    return (
        field(2, 2, "android")
        + field(3, 2, "phone")
        + field(6, 2, cookie_value("buvid3") or "0")
        + field(7, 2, "android")
    )


def device_blob() -> bytes:
    """bilibili.metadata.device.Device 的近似编码。"""
    return (
        field(1, 0, 1)  # app_id
        + field(3, 2, cookie_value("buvid3") or "0")
        + field(4, 2, "android")
        + field(5, 2, "android")
        + field(6, 2, "vivo")
        + field(7, 2, "iPA2451")
        + field(8, 2, "14")
    )


def call(channel, path: str, payload: bytes, meta: list[tuple[str, bytes]]) -> None:
    method = channel.unary_unary(
        path,
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    try:
        response, call_obj = method.with_call(payload, metadata=meta, timeout=15)
        print(f"  OK  bytes={len(response)} head={response[:24].hex()}")
        print("  trailers:", dict(call_obj.trailing_metadata() or ()))
    except grpc.RpcError as exc:
        print(f"  ERR code={exc.code()} details={str(exc.details())[:140]}")
        trailers = dict(exc.trailing_metadata() or ())
        if trailers:
            print("  trailers:", {k: str(v)[:60] for k, v in trailers.items()})


def main() -> int:
    channel = grpc.secure_channel(TARGET, grpc.ssl_channel_credentials())
    meta_common = [
        ("x-bili-metadata-bin", metadata_blob()),
        ("x-bili-device-bin", device_blob()),
        ("x-bili-aurora-zone", b"sh001"),
        ("x-bili-mid", (cookie_value("DedeUserID") or "0").encode()),
        ("user-agent", b"grpc-java-okhttp/1.0"),
    ]

    print("[A] ModeStatus（无元数据）")
    call(channel, "/bilibili.app.interface.v1.Teenagers/ModeStatus", b"", [])

    print("[B] ModeStatus（带 app 元数据）")
    call(channel, "/bilibili.app.interface.v1.Teenagers/ModeStatus", b"", meta_common)

    aid, cid = 80433022, 137649199
    dm_req = field(1, 0, aid) + field(2, 0, cid) + field(3, 0, 1)

    print("[C] DmView（元数据，不含 access_key）")
    call(
        channel,
        "/bilibili.community.service.dm.v1.DM/DmView",
        dm_req,
        meta_common,
    )

    print("[D] DmView（加 cookie 元数据）")
    meta_cookie = meta_common + [("cookie", cookies().encode())]
    call(channel, "/bilibili.community.service.dm.v1.DM/DmView", dm_req, meta_cookie)

    print("[E] DmView（加 authorization 元数据）")
    meta_auth = meta_common + [
        ("authorization", ("ident=" + (cookie_value("DedeUserID") or "0")).encode())
    ]
    call(channel, "/bilibili.community.service.dm.v1.DM/DmView", dm_req, meta_auth)
    return 0


if __name__ == "__main__":
    sys.exit(main())
