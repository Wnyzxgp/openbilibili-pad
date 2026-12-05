"""带真实 buvid3 的 BAPI 网关探测：Feed/DynamicRepost。

用法：python tools/probe_bapi_repost.py [源动态id]
"""

import sys

import grpc

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from probe_grpc_player import f  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

KEY_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\access_key.txt"
COOKIE_FILE = r"E:\AndroidApps\OpenBilibili\tools\.secrets\cookies.txt"
MID_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\mid.txt"
DEFAULT_DYN = "1270599270614958116"


def read(path: str) -> str:
    try:
        with open(path, encoding="utf-8") as fh:
            return fh.read().strip()
    except OSError:
        return ""


def cookie_value(name: str) -> str:
    raw = read(COOKIE_FILE)
    for part in raw.split(";"):
        part = part.strip()
        if part.startswith(name + "="):
            return part.split("=", 1)[1]
    return ""


def metadata(access_key: str, buvid: str, uid: str) -> list[tuple[str, bytes]]:
    meta = f(1, 2, access_key) + f(2, 2, "android") + f(3, 2, "phone") + f(4, 0, 8100000)
    meta += f(5, 2, "bili") + f(6, 2, buvid) + f(7, 2, "android")
    dev = (
        f(1, 0, 1)
        + f(2, 0, 8100000)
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
        ("authorization", f"identify_v1 {access_key}".encode()),
    ]
    if uid:
        headers.append(("x-bili-mid", uid.encode()))
    return headers


def main() -> int:
    dyn = int(sys.argv[1]) if len(sys.argv) > 1 else int(DEFAULT_DYN)
    key = read(KEY_FILE)
    buvid = cookie_value("buvid3") or cookie_value("buvid4")
    uid = read(MID_FILE) or cookie_value("DedeUserID")
    print("buvid:", (buvid or "(none)")[:20], "uid:", uid)

    payload = f(1, 0, int(uid or 0)) + f(3, 2, f(1, 0, dyn))
    channel = grpc.secure_channel("app.bilibili.com:443", grpc.ssl_channel_credentials())
    paths = [
        "/bilibili.dynamic.interfaces.feed.v1.Feed/DynamicRepost",
        "/bilibili.dynamic.interfaces.feed.v1.Feed/CreateDyn",
    ]
    for path in paths:
        method = channel.unary_unary(path, request_serializer=lambda x: x, response_deserializer=lambda x: x)
        try:
            response, _ = method.with_call(payload, metadata=metadata(key, buvid, uid), timeout=12)
            print(f"[{path}] OK bytes={len(response)}")
        except grpc.RpcError as exc:
            print(f"[{path}] {exc.code()} {str(exc.details())[:60]}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
