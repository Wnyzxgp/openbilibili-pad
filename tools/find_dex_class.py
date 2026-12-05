"""在 HD APK 里定位包含指定类的 dex，并打印命中 dex 名。

用法：python tools/find_dex_class.py <apk> <class-descriptor>
"""

import sys
import zipfile

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: find_dex_class.py <apk> <class descriptor>")
        return 2
    apk, needle = sys.argv[1], sys.argv[2]
    raw = needle.encode()
    with zipfile.ZipFile(apk) as zf:
        names = sorted(n for n in zf.namelist() if n.endswith(".dex"))
        for name in names:
            data = zf.read(name)
            if raw in data:
                print(f"HIT {name} size={len(data)//1024}KB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
