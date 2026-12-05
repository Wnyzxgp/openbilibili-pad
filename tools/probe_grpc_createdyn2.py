"""探测 BAPI 网关（app.bilibili.com）上的 CreateDyn，比较不同元数据组合。

用法：python tools/probe_grpc_createdyn2.py
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_accesskey2 import metadata  # noqa: E402
from probe_grpc_createdyn import request_bytes  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"

PATHS = [
    "/bilibili.app.dynamic.v2.Dynamic/CreateDyn",
    "/bilibili.app.dynamic.v2.Dynamic/DynCreate",
    "/bilibili.dynamic.interfaces.feed.v1.Feed/CreateDyn",
]


def main() -> int:
    key = open(KEY_FILE, encoding="ascii").read().strip()
    payload = request_bytes()
    channel = grpc.secure_channel("app.bilibili.com:443", grpc.ssl_channel_credentials())

    variants = [
        ("no-metadata", []),
        ("access_key-only", [("authorization", f"identify_v1 {key}".encode())]),
        ("moss-metadata", metadata(key, True)),
    ]

    for path in PATHS:
        method = channel.unary_unary(
            path,
            request_serializer=lambda x: x,
            response_deserializer=lambda x: x,
        )
        for label, md in variants:
            try:
                response, _ = method.with_call(payload, metadata=md, timeout=12)
                print(f"[{path} | {label}] OK bytes={len(response)}")
            except grpc.RpcError as exc:
                print(f"[{path} | {label}] {exc.code()} {str(exc.details())[:44]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
