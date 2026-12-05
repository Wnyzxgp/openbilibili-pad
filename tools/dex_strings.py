"""从 APK 里提取 dex 的类名与字符串（纯标准库，不依赖反编译工具）。

用途：定位原生 App 中手势相关的类/常量名，作为实现参考。
仅做静态读取，不修改任何文件。

用法：
    python tools/dex_strings.py <apk> [-k gesture] [--limit 40]
"""

import argparse
import io
import struct
import sys
import zipfile

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def read_uleb128(data: bytes, pos: int) -> tuple[int, int]:
    result = 0
    shift = 0
    while True:
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7F) << shift
        if byte < 0x80:
            break
        shift += 7
    return result, pos


def dex_strings(data: bytes) -> tuple[list[str], list[str]]:
    """返回 (strings, type_descriptors)。"""
    if data[:4] != b"dex\n":
        return [], []
    string_ids_size, string_ids_off = struct.unpack_from("<II", data, 0x38)
    type_ids_size, type_ids_off = struct.unpack_from("<II", data, 0x40)

    strings = []
    for i in range(string_ids_size):
        off = struct.unpack_from("<I", data, string_ids_off + i * 4)[0]
        _, pos = read_uleb128(data, off)  # utf16 length
        end = data.index(b"\x00", pos)
        raw = data[pos:end]
        try:
            strings.append(raw.decode("utf-8", errors="replace"))
        except Exception:  # noqa: BLE001
            strings.append("")

    types = []
    for i in range(type_ids_size):
        idx = struct.unpack_from("<I", data, type_ids_off + i * 4)[0]
        if idx < len(strings):
            types.append(strings[idx])
    return strings, types


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("apk")
    parser.add_argument("-k", "--keyword", default="gesture")
    parser.add_argument("--limit", type=int, default=40)
    parser.add_argument("--classes-only", action="store_true")
    args = parser.parse_args()

    keyword = args.keyword.lower()
    class_hits: list[str] = []
    string_hits: list[str] = []
    total_dex = 0

    with zipfile.ZipFile(args.apk) as zf:
        dex_names = [n for n in zf.namelist() if n.endswith(".dex")]
        for name in dex_names:
            total_dex += 1
            data = zf.read(name)
            strings, types = dex_strings(data)
            for t in types:
                if keyword in t.lower() and t not in class_hits:
                    class_hits.append(t)
            for s in strings:
                low = s.lower()
                if keyword in low and s not in string_hits:
                    string_hits.append(s)

    print(f"DEX_COUNT={total_dex} CLASS_HITS={len(class_hits)} STRING_HITS={len(string_hits)}")
    if not args.classes_only:
        for s in string_hits[: args.limit]:
            print(f"S: {s}")
    print("--- classes ---")
    for c in class_hits[: args.limit]:
        print(f"C: {c}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
