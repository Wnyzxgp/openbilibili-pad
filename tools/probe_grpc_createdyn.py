"""探测动态转发（CreateDyn）的 gRPC 路径与最小请求。

用法：python tools/probe_grpc_createdyn.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_accesskey2 import metadata  # noqa: E402
from probe_grpc_player import f  # noqa: E402
from probe_grpc_quality import fields  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"
DYN_ID = 1270599270614958116

PATHS = [
    "/bilibili.dynamic.interfaces.feed.v1.Feed/CreateDyn",
    "/bilibili.dynamic.interfaces.feed.v1.FeedMoss/CreateDyn",
    "/bilibili.dynamic.interfaces.feed.v1.Api/CreateDyn",
]


def request_bytes() -> bytes:
    # CreateDynReq: meta=1, content=2, scene=3, repostSrc=5
    # Meta(w1): appMeta=1, loc=2, repostMode=3 → 转发时 repostMode=1
    meta = f(3, 0, 1)
    # KCreateContent: contents=1 (repeated u), title=2；u: rawText=1, type=2
    item = f(1, 2, "probe") + f(2, 0, 1)
    content = f(1, 2, item)
    # RepostSrc(d0): dynId=1, revsId=2
    repost = f(1, 0, DYN_ID)
    return f(1, 2, meta) + f(2, 2, content) + f(3, 0, 4) + f(5, 2, repost)


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    payload = request_bytes()
    print("payload bytes:", len(payload))
    hosts = ["grpc.biliapi.net:443", "grpc.bilibili.com:443", "app.bilibili.com:443"]
    for host in hosts:
        channel = grpc.secure_channel(host, grpc.ssl_channel_credentials())
        for path in PATHS:
            method = channel.unary_unary(path, request_serializer=lambda x: x, response_deserializer=lambda x: x)
            try:
                response, _ = method.with_call(payload, metadata=metadata(key, True), timeout=12)
                print(f"[{host} {path}] OK bytes={len(response)}")
            except grpc.RpcError as exc:
                print(f"[{host} {path}] {exc.code()} {str(exc.details())[:40]}")
    return 0




if __name__ == "__main__":
    sys.exit(main())
