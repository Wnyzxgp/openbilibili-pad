"""极简 asar 读取器：列出内容 / 提取文件 / 全文搜索。

用法：
    python tools/asar_tool.py list  <asar> [前缀]
    python tools/asar_tool.py find  <asar> <关键字>
    python tools/asar_tool.py cat   <asar> <内部路径>
"""

import json
import struct
import sys


def load_header(path):
    with open(path, "rb") as handle:
        head = handle.read(16)
        size_a, header_size, _payload, json_size = struct.unpack("<IIII", head)
        if size_a != 4:
            raise SystemExit("不是 asar 文件")
        raw = handle.read(header_size)
        text = raw[: json_size or header_size].decode("utf-8", "ignore").rstrip("\x00")
        return json.loads(text), 8 + header_size


def walk(node, prefix=""):
    for name, item in node.get("files", {}).items():
        path = f"{prefix}/{name}" if prefix else name
        if "files" in item:
            yield from walk(item, path)
        else:
            yield path, item


def read_file(asar, base, item):
    with open(asar, "rb") as handle:
        handle.seek(base + int(item.get("offset", 0)))
        return handle.read(int(item.get("size", 0)))


def main():
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    cmd, asar = sys.argv[1], sys.argv[2]
    tree, base = load_header(asar)

    if cmd == "list":
        prefix = sys.argv[3] if len(sys.argv) > 3 else ""
        for path, item in walk(tree):
            if path.startswith(prefix):
                print(f"{item.get('size', 0):>10}  {path}")
    elif cmd == "find":
        keyword = sys.argv[3].lower()
        for path, _item in walk(tree):
            if keyword in path.lower():
                print(path)
    elif cmd == "cat":
        target = sys.argv[3].lstrip("/")
        for path, item in walk(tree):
            if path == target:
                sys.stdout.write(read_file(asar, base, item).decode("utf-8", "ignore"))
                return
        raise SystemExit(f"找不到 {target}")


if __name__ == "__main__":
    main()
