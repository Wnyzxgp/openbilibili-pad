"""试字幕接口的字段组合，找能返回 0 的那个。

用法：python tools/probe_grpc_subtitle2.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f, metadata, top_fields  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    method = channel.unary_unary(
        "/bilibili.subtitle.Subtitle/SubtitleView",
        request_serializer=lambda x: x,
        response_deserializer=lambda x: x,
    )
    aid, cid = 80433022, 137649199
    combos = {
        "f1=aid,f2=cid": f(1, 0, aid) + f(2, 0, cid),
        "f2=aid,f3=cid": f(2, 0, aid) + f(3, 0, cid),
        "f1=1,f2=aid,f3=cid": f(1, 0, 1) + f(2, 0, aid) + f(3, 0, cid),
        "f2=aid,f3=cid,f4=1": f(2, 0, aid) + f(3, 0, cid) + f(4, 0, 1),
        "f2=aid,f3=cid,f5=0": f(2, 0, aid) + f(3, 0, cid) + f(5, 0, 0),
    }
    for label, request in combos.items():
        try:
            response, _ = method.with_call(request, metadata=metadata(), timeout=20)
            print(f"[{label}] OK bytes={len(response)}")
            print("   fields:", ", ".join(top_fields(response)))
        except grpc.RpcError as exc:
            print(f"[{label}] ERR {exc.code()} {str(exc.details())[:80]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
