"""Cheap device UI queries over adb, without dumping the whole hierarchy.

The plugin's device_ui returns every node (huge). This helper answers one
question at a time and prints a few compact lines, so a verification step costs
tens of tokens instead of thousands.

Usage:
    python tools/ui.py find "继续安装"          # nodes whose text/desc contains it
    python tools/ui.py tap "继续安装"           # find + tap the first match
    python tools/ui.py wait "已关注" --timeout 20
    python tools/ui.py wait-gone "加载中" --timeout 20
    python tools/ui.py dump [--limit 40]       # compact list of all labelled nodes
    python tools/ui.py current                 # foreground package + activity

Options:
    --index N     pick the N-th match (default 0)
    --exact       require exact text/desc match
    --timeout S   polling deadline for wait/wait-gone (default 15)
    --tablet-scale  print device pixels (default) or "dp"?

Output lines look like:
    MATCH text="继续安装" cls=android.widget.Button tap=1409,1698 bounds=[1022,1640][1797,1755]
"""

import argparse
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = r"D:\ADB\platform-tools\adb.exe"

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def adb(*args: str, timeout: int = 30) -> str:
    proc = subprocess.run(
        [ADB, *args],
        capture_output=True,
        timeout=timeout,
    )
    return proc.stdout.decode("utf-8", errors="replace")


def dump_xml() -> ET.Element | None:
    adb("shell", "uiautomator", "dump", "/sdcard/_ui_query.xml")
    raw = adb("shell", "cat", "/sdcard/_ui_query.xml")
    raw = raw.strip()
    if not raw or not raw.startswith("<"):
        return None
    raw = raw[raw.index("<"):]
    try:
        return ET.fromstring(raw)
    except ET.ParseError:
        return None


def parse_bounds(value: str):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", value or "")
    if not m:
        return None
    x1, y1, x2, y2 = (int(g) for g in m.groups())
    return x1, y1, x2, y2


def iter_nodes(root: ET.Element):
    for node in root.iter("node"):
        bounds = parse_bounds(node.get("bounds", ""))
        if bounds is None:
            continue
        x1, y1, x2, y2 = bounds
        yield {
            "text": node.get("text") or "",
            "desc": node.get("content-desc") or "",
            "cls": node.get("class") or "",
            "clickable": node.get("clickable") == "true",
            "checked": node.get("checked") == "true",
            "bounds": bounds,
            "tap": ((x1 + x2) // 2, (y1 + y2) // 2),
        }


def label(node) -> str:
    return node["text"] or node["desc"]


def find_matches(nodes, needle: str, exact: bool = False):
    out = []
    for node in nodes:
        text, desc = node["text"], node["desc"]
        if exact:
            if text == needle or desc == needle:
                out.append(node)
        else:
            if needle in text or needle in desc:
                out.append(node)
    return out


def fmt(node) -> str:
    text = node["text"] or node["desc"]
    return (
        f'MATCH text="{text}" cls={node["cls"].split(".")[-1]} '
        f'tap={node["tap"][0]},{node["tap"][1]} bounds={list(node["bounds"])}'
    )


def cmd_current() -> int:
    out = adb("shell", "dumpsys", "window")
    focus = [ln.strip() for ln in out.splitlines() if "mCurrentFocus" in ln]
    for line in focus:
        if "Window{" in line:
            print("FOCUS=" + line.split("mCurrentFocus=")[-1].strip())
            return 0
    print("FOCUS=unknown")
    return 0


def cmd_dump(limit: int) -> int:
    root = dump_xml()
    if root is None:
        print("DUMP=failed")
        return 1
    nodes = [n for n in iter_nodes(root) if label(n).strip()]
    print(f"NODES={len(nodes)}")
    for node in nodes[:limit]:
        print(fmt(node))
    if len(nodes) > limit:
        print(f"... {len(nodes) - limit} more")
    return 0


def cmd_find(needle: str, exact: bool) -> int:
    root = dump_xml()
    if root is None:
        print("DUMP=failed")
        return 1
    matches = find_matches(iter_nodes(root), needle, exact)
    print(f"MATCHES={len(matches)}")
    for node in matches[:8]:
        print(fmt(node))
    return 0 if matches else 1


def cmd_tap(needle: str, exact: bool, index: int) -> int:
    root = dump_xml()
    if root is None:
        print("DUMP=failed")
        return 1
    matches = find_matches(iter_nodes(root), needle, exact)
    if len(matches) <= index:
        print(f"MATCHES={len(matches)} (need index {index})")
        return 1
    node = matches[index]
    adb("shell", "input", "tap", str(node["tap"][0]), str(node["tap"][1]))
    print(f'TAPPED "{label(node)}" at {node["tap"][0]},{node["tap"][1]} MATCHES={len(matches)}')
    return 0


def cmd_wait(needle: str, timeout: float, exact: bool, gone: bool) -> int:
    deadline = time.time() + timeout
    while time.time() < deadline:
        root = dump_xml()
        matches = find_matches(iter_nodes(root), needle, exact) if root is not None else []
        if gone and not matches:
            print(f'GONE "{needle}" after {timeout - (deadline - time.time()):.1f}s')
            return 0
        if not gone and matches:
            elapsed = timeout - (deadline - time.time())
            print(f'FOUND "{needle}" after {elapsed:.1f}s MATCHES={len(matches)}')
            print(fmt(matches[0]))
            return 0
        time.sleep(0.6)
    print(f'TIMEOUT "{needle}" after {timeout:.0f}s (gone={gone})')
    return 1


def main() -> int:
    parser = argparse.ArgumentParser(add_help=True)
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_find = sub.add_parser("find")
    p_find.add_argument("needle")
    p_find.add_argument("--exact", action="store_true")

    p_tap = sub.add_parser("tap")
    p_tap.add_argument("needle")
    p_tap.add_argument("--exact", action="store_true")
    p_tap.add_argument("--index", type=int, default=0)

    p_wait = sub.add_parser("wait")
    p_wait.add_argument("needle")
    p_wait.add_argument("--timeout", type=float, default=15)
    p_wait.add_argument("--exact", action="store_true")

    p_gone = sub.add_parser("wait-gone")
    p_gone.add_argument("needle")
    p_gone.add_argument("--timeout", type=float, default=15)
    p_gone.add_argument("--exact", action="store_true")

    p_dump = sub.add_parser("dump")
    p_dump.add_argument("--limit", type=int, default=40)

    sub.add_parser("current")

    args = parser.parse_args()

    if args.cmd == "find":
        return cmd_find(args.needle, args.exact)
    if args.cmd == "tap":
        return cmd_tap(args.needle, args.exact, args.index)
    if args.cmd == "wait":
        return cmd_wait(args.needle, args.timeout, args.exact, gone=False)
    if args.cmd == "wait-gone":
        return cmd_wait(args.needle, args.timeout, args.exact, gone=True)
    if args.cmd == "dump":
        return cmd_dump(args.limit)
    if args.cmd == "current":
        return cmd_current()
    return 2


if __name__ == "__main__":
    sys.exit(main())
