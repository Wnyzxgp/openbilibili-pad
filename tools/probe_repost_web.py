"""探测网页版（Cookie + csrf）转发接口。

用法：python tools/probe_repost_web.py
"""

import sys

sys.path.insert(0, r"E:\AndroidApps\OpenBilibili\tools")

from bili import csrf, post  # noqa: E402

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

DYN_ID = "1270599270614958116"


def main() -> int:
    token = csrf()
    print("csrf len =", len(token))
    candidates = [
        "https://api.bilibili.com/x/dynamic/feed/repost",
        "https://api.bilibili.com/x/dynamic/repost",
        "https://api.bilibili.com/x/web-interface/dynamic/repost",
        "https://api.vc.bilibili.com/dynamic_repost/v1/dynamic_repost/repost",
        "https://api.bilibili.com/x/dynamic/feed/create/dyn",
    ]
    for url in candidates:
        try:
            payload = post(
                url,
                {
                    "dynamic_id": DYN_ID,
                    "content": "probe",
                    "csrf": token,
                    "dyn_type": "1",
                    "rid": DYN_ID,
                    "type": "1",
                },
                referer="https://t.bilibili.com/",
            )
            print(f"[{url.split('//')[-1][:52]}] code={payload.get('code')} msg={str(payload.get('message'))[:32]}")
        except Exception as exc:  # noqa: BLE001
            print(f"[{url.split('//')[-1][:52]}] ERR {exc}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
