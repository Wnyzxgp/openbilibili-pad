"""把 /dynamic_repost/v1/... 当 gRPC 方法路径试（带 access_key 元数据）。

用法：python tools/probe_grpc_repost.py [源动态id]
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_accesskey2 import metadata  # noqa: E402
from probe_grpc_player import f  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"
DEFAULT_DYN = "1270599270614958116"

PATHS = [
    "/dynamic_repost/v1/dynamic_repost/repost",
    "/dynamic_repost.v1.dynamic_repost/repost",
    "/dynamic_repost.v1.DynamicRepost/Repost",
    "/dynamic_repost.v1.DynamicRepost/RepostV2",
    "/dynamic_repost/v1.DynamicRepost/Repost",
]


def main() -> int:
    dyn = int(sys.argv[1]) if len(sys.argv) > 1 else int(DEFAULT_DYN)
    key = open(KEY_FILE, encoding="ascii").read().strip()
    # 猜测请求：dyn_id=1(number) / dynamic_id=1 / content=2(string) / uid=3
    payload = f(1, 0, dyn) + f(2, 2, "openbili-grpc")
    print("payload bytes:", len(payload))

    channel = grpc.secure_channel("grpc.biliapi.net:443", grpc.ssl_channel_credentials())
    for path in PATHS:
        method = channel.unary_unary(path, request_serializer=lambda x: x, response_deserializer=lambda x: x)
        try:
            response, _ = method.with_call(payload, metadata=metadata(key, True), timeout=12)
            print(f"[{path}] OK bytes={len(response)} hex={response[:24].hex()}")
        except grpc.RpcError as exc:
            print(f"[{path}] {exc.code()} {str(exc.details())[:50]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
