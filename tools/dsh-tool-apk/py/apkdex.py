#!/usr/bin/env python3
"""Stdlib-only dex inspection helper for the dsh-tool-apk plugin.

Reads classes and strings straight out of an APK zip, or extracts one dex for
dexdump. Every command prints one JSON object and never needs third-party
packages, network access, or a build step.

Commands:
    apkdex.py info    <apk>
    apkdex.py scan    <apk> --query Q [--kinds class|string|both] [--limit N]
    apkdex.py classes <apk> --dex classes17.dex [--prefix com/foo] [--limit N]
    apkdex.py extract <apk> --dex classes17.dex --out <path>
"""

from __future__ import annotations

import argparse
import json
import os
import re
import struct
import sys
import zipfile

MAX_UNIQUE_TRACKED = 200_000
CLASS_DESCRIPTOR_RE = re.compile(r"^L[A-Za-z0-9_$/]+;$")


def _uleb128(data: bytes, pos: int) -> tuple[int, int]:
    result = 0
    shift = 0
    while True:
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7F) << shift
        if byte < 0x80:
            return result, pos
        shift += 7


def _string_at(data: bytes, string_ids_off: int, index: int) -> str:
    off = struct.unpack_from("<I", data, string_ids_off + index * 4)[0]
    _, pos = _uleb128(data, off)
    end = data.find(b"\x00", pos)
    if end < 0:
        return ""
    return data[pos:end].decode("utf-8", errors="replace")


def _header(data: bytes) -> None:
    if data[:4] != b"dex\n":
        raise ValueError("not a dex file")


def _string_table(data: bytes):
    _header(data)
    size, off = struct.unpack_from("<II", data, 0x38)
    for index in range(size):
        yield _string_at(data, off, index)


def _class_descriptors(data: bytes):
    """Yield descriptors of classes *defined* in this dex (class_defs)."""
    _header(data)
    string_ids_off = struct.unpack_from("<I", data, 0x3C)[0]
    type_ids_off = struct.unpack_from("<I", data, 0x44)[0]
    class_defs_size, class_defs_off = struct.unpack_from("<II", data, 0x60)
    for index in range(class_defs_size):
        class_idx = struct.unpack_from("<I", data, class_defs_off + index * 32)[0]
        type_index = struct.unpack_from("<I", data, type_ids_off + class_idx * 4)[0]
        yield _string_at(data, string_ids_off, type_index)


def _dex_entries(zf: zipfile.ZipFile) -> list[str]:
    names = [name for name in zf.namelist() if name.endswith(".dex")]
    return sorted(names, key=lambda name: (len(name), name))


def _result(payload: dict) -> int:
    print(json.dumps(payload, ensure_ascii=False, separators=(",", ":")))
    return 0


def command_info(apk: str) -> int:
    with zipfile.ZipFile(apk) as zf:
        entries = [
            {"name": name, "size": zf.getinfo(name).file_size}
            for name in _dex_entries(zf)
        ]
    return _result({"ok": True, "dexCount": len(entries), "dexes": entries})


def command_scan(apk: str, query: str, kinds: str, limit: int) -> int:
    needle = query.casefold()
    candidate_limit = min(max(limit * 8, 100), 1000)
    classes: list[dict] = []
    strings: list[dict] = []
    class_total = 0
    string_total = 0
    class_seen: set[str] = set()
    string_seen: set[str] = set()
    approximate = False
    dex_count = 0

    def class_rank(descriptor: str) -> tuple[int, int, str]:
        simple = descriptor[descriptor.rfind("/") + 1:]
        folded = simple.casefold()
        if folded == f"{needle};" or folded == needle:
            return (0, len(descriptor), descriptor)
        if folded.startswith(needle):
            return (1, len(descriptor), descriptor)
        return (2, len(descriptor), descriptor)

    def remember_class(name: str, dex: str) -> None:
        nonlocal class_total, approximate
        if name in class_seen:
            return
        if len(class_seen) < MAX_UNIQUE_TRACKED:
            class_seen.add(name)
            class_total += 1
            if len(classes) < candidate_limit:
                classes.append({"name": name, "dex": dex})
        else:
            approximate = True

    def remember_string(value: str, dex: str) -> None:
        nonlocal string_total, approximate
        if value in string_seen:
            return
        if len(string_seen) < MAX_UNIQUE_TRACKED:
            string_seen.add(value)
            string_total += 1
            if len(strings) < limit:
                strings.append({"value": value, "dex": dex})
        else:
            approximate = True

    wants_class = kinds in ("class", "both")
    wants_string = kinds in ("string", "both")

    with zipfile.ZipFile(apk) as zf:
        for name in _dex_entries(zf):
            dex_count += 1
            data = zf.read(name)
            if wants_class:
                for descriptor in _class_descriptors(data):
                    if needle in descriptor.casefold():
                        remember_class(descriptor, name)
            if wants_string:
                for value in _string_table(data):
                    if not value or needle not in value.casefold():
                        continue
                    if CLASS_DESCRIPTOR_RE.match(value):
                        # Descriptors are reported through the class channel.
                        continue
                    remember_string(value, name)

    classes.sort(key=lambda item: class_rank(item["name"]))
    del classes[limit:]
    return _result({
        "ok": True,
        "apk": apk,
        "dexCount": dex_count,
        "query": query,
        "kinds": kinds,
        "classes": classes,
        "strings": strings,
        "classTotal": class_total,
        "stringTotal": string_total,
        "approximate": approximate,
    })


def command_classes(apk: str, dex: str, prefix: str | None, limit: int) -> int:
    with zipfile.ZipFile(apk) as zf:
        names = zf.namelist()
        if dex not in names:
            available = ", ".join(_dex_entries(zf)[:12])
            raise ValueError(f"{dex} is not in the APK; available: {available}")
        data = zf.read(dex)

    normalized = (prefix or "").strip()
    if normalized:
        normalized = normalized.lstrip("L").rstrip(";").replace(".", "/")
    matched: list[str] = []
    total = 0
    for descriptor in _class_descriptors(data):
        if normalized and not descriptor.startswith("L" + normalized):
            continue
        total += 1
        if len(matched) < limit:
            matched.append(descriptor)
    return _result({
        "ok": True,
        "apk": apk,
        "dex": dex,
        "prefix": normalized,
        "total": total,
        "classes": matched,
    })


def command_extract(apk: str, dex: str, out: str) -> int:
    with zipfile.ZipFile(apk) as zf:
        if dex not in zf.namelist():
            raise ValueError(f"{dex} is not in the APK")
        data = zf.read(dex)
    parent = os.path.dirname(os.path.abspath(out))
    os.makedirs(parent, exist_ok=True)
    temporary = out + ".tmp"
    with open(temporary, "wb") as handle:
        handle.write(data)
    os.replace(temporary, out)
    return _result({"ok": True, "dex": dex, "path": out, "size": len(data)})


def main() -> int:
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)

    info = sub.add_parser("info")
    info.add_argument("apk")

    scan = sub.add_parser("scan")
    scan.add_argument("apk")
    scan.add_argument("--query", required=True)
    scan.add_argument("--kinds", choices=["class", "string", "both"], default="both")
    scan.add_argument("--limit", type=int, default=30)

    classes = sub.add_parser("classes")
    classes.add_argument("apk")
    classes.add_argument("--dex", required=True)
    classes.add_argument("--prefix", default=None)
    classes.add_argument("--limit", type=int, default=50)

    extract = sub.add_parser("extract")
    extract.add_argument("apk")
    extract.add_argument("--dex", required=True)
    extract.add_argument("--out", required=True)

    args = parser.parse_args()

    try:
        if args.command == "info":
            return command_info(args.apk)
        if args.command == "scan":
            return command_scan(args.apk, args.query, args.kinds, max(1, args.limit))
        if args.command == "classes":
            return command_classes(args.apk, args.dex, args.prefix, max(1, args.limit))
        if args.command == "extract":
            return command_extract(args.apk, args.dex, args.out)
    except (OSError, ValueError, zipfile.BadZipFile) as error:
        message = str(error).replace("\n", " ").strip() or error.__class__.__name__
        return _result({"ok": False, "error": message})
    return 1


if __name__ == "__main__":
    sys.exit(main())
