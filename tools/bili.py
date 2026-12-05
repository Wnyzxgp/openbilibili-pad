"""Bilibili HTTP helper with no import side effects.

Every probe script used to re-declare UA/cookies (and some imported
probe_progress.py, which printed extra lines and polluted the output).
Import this instead:

    from bili import get, post, json_get, csrf

    data = get("https://api.bilibili.com/x/msgfeed/unread")["data"]

CLI (quick smoke test):
    python tools/bili.py get https://api.bilibili.com/x/msgfeed/unread
"""

import json
import os
import sys
import urllib.parse
import urllib.request

UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)

_HERE = os.path.dirname(os.path.abspath(__file__))
COOKIE_FILE = os.path.join(_HERE, ".secrets", "cookies.txt")
DEFAULT_REFERER = "https://www.bilibili.com/"

_cookies = None


def cookies() -> str:
    global _cookies
    if _cookies is None:
        try:
            with open(COOKIE_FILE, encoding="utf-8") as fh:
                _cookies = fh.read().strip()
        except OSError:
            _cookies = ""
    return _cookies


def cookie_value(name: str) -> str:
    for part in cookies().split(";"):
        key, _, value = part.strip().partition("=")
        if key == name:
            return value
    return ""


def csrf() -> str:
    return cookie_value("bili_jct")


def uid() -> str:
    return cookie_value("DedeUserID")


def _request(url: str, referer: str, data: bytes | None = None, timeout: int = 12):
    headers = {
        "User-Agent": UA,
        "Referer": referer,
        "Cookie": cookies(),
        "Accept": "application/json, text/plain, */*",
    }
    if data is not None:
        headers["Content-Type"] = "application/x-www-form-urlencoded"
    req = urllib.request.Request(url, data=data, headers=headers)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read()


def get(url: str, referer: str = DEFAULT_REFERER, timeout: int = 12) -> dict:
    """GET and decode JSON. Returns {"code": "ERR", "message": ...} on failure."""
    try:
        return json.loads(_request(url, referer, timeout=timeout))
    except Exception as exc:  # noqa: BLE001 - probes want the message, not a traceback
        return {"code": "ERR", "message": str(exc)[:160]}


def post(url: str, form: dict, referer: str = DEFAULT_REFERER, timeout: int = 12) -> dict:
    """POST a form (csrf must be included by the caller when required)."""
    body = urllib.parse.urlencode(form).encode()
    try:
        return json.loads(_request(url, referer, data=body, timeout=timeout))
    except Exception as exc:  # noqa: BLE001
        return {"code": "ERR", "message": str(exc)[:160]}


def summarize(payload: dict, keys: int = 8) -> str:
    """One-line summary of an API reply, handy for probe output."""
    code = payload.get("code")
    msg = str(payload.get("message", ""))[:40]
    data = payload.get("data")
    if isinstance(data, dict):
        shape = ", ".join(list(data.keys())[:keys])
        return f"code={code} msg={msg} data{{{shape}}}"
    if isinstance(data, list):
        return f"code={code} msg={msg} data[{len(data)}]"
    return f"code={code} msg={msg}"


def main(argv: list[str]) -> int:
    if len(argv) < 3 or argv[1] not in ("get", "post"):
        print(__doc__)
        return 2
    method, url = argv[1], argv[2]
    referer = argv[3] if len(argv) > 3 else DEFAULT_REFERER
    payload = get(url, referer) if method == "get" else post(url, {}, referer)
    print(summarize(payload))
    print(json.dumps(payload, ensure_ascii=False)[:600])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
