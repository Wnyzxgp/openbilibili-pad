"""检查 B 站 gRPC 的错误码位置：响应头(initial metadata) 还是 trailer。

OkHttp 读不到 HTTP/2 trailer，所以这个结论决定 App 端实现方式。

用法：python tools/probe_grpc_headers.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f, metadata  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())

    # 1) 一个必然域名错误的请求：DmView 传不存在的 aid/cid
    method = channel.unary_unary(
        "/bilibili.community.service.dm.v1.DM/DmView",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    bad = f(1, 0, 1) + f(2, 0, 1) + f(3, 0, 1)
    try:
        response, call = method.with_call(bad, metadata=metadata(), timeout=15)
        print("OK bytes:", len(response))
    except grpc.RpcError as exc:
        print("ERR code:", exc.code(), "details:", str(exc.details())[:80])
        print("  initial_metadata:", {k: str(v)[:60] for k, v in (exc.initial_metadata() or ())})
        print("  trailing_metadata:", {k: str(v)[:60] for k, v in (exc.trailing_metadata() or ())})

    # 2) 正常请求：看 initial metadata 里有没有 bili-status-code
    good = f(1, 0, 80433022) + f(2, 0, 137649199) + f(3, 0, 1)
    try:
        response, call = method.with_call(good, metadata=metadata(), timeout=15)
        print("good bytes:", len(response))
        print("  initial:", {k: str(v)[:40] for k, v in (call.initial_metadata() or ())})
        print("  trailing:", {k: str(v)[:40] for k, v in (call.trailing_metadata() or ())})
    except grpc.RpcError as exc:
        print("good ERR:", exc.code(), str(exc.details())[:60])
    return 0


if __name__ == "__main__":
    sys.exit(main())
