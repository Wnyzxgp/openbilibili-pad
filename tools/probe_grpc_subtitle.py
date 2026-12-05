"""用正确的 moss 描述符试字幕接口：bilibili.subtitle.Subtitle/SubtitleView。

用法：python tools/probe_grpc_subtitle.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f, metadata, top_fields  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    path = "/bilibili.subtitle.Subtitle/SubtitleView"
    method = channel.unary_unary(
        path, request_serializer=lambda x: x, response_deserializer=lambda x: x
    )
    aid, cid = 80433022, 137649199
    request = f(1, 0, aid) + f(2, 0, cid)
    try:
        response, _ = method.with_call(request, metadata=metadata(), timeout=20)
        print(f"{path} OK bytes={len(response)}")
        print(" fields:", ", ".join(top_fields(response)))
    except grpc.RpcError as exc:
        print(f"{path} ERR {exc.code()} {str(exc.details())[:120]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
