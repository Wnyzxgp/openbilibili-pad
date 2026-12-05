"""Relaunch the app and wait until it is actually on screen.

Replaces the usual 3-call dance (am force-stop / am start / sleep + device_ui).
Prints one line when the app window is focused.

Usage:
    python tools/launch.py                 # relaunch com.openbili.pad
    python tools/launch.py --no-restart    # just wait for it to be focused
    python tools/launch.py --timeout 25
"""

import argparse
import subprocess
import sys
import time

ADB = r"D:\ADB\platform-tools\adb.exe"
PKG = "com.openbili.pad"
ACTIVITY = f"{PKG}/.MainActivity"


def adb(*args: str, timeout: int = 30) -> str:
    proc = subprocess.run([ADB, *args], capture_output=True, timeout=timeout)
    return proc.stdout.decode("utf-8", errors="replace")


def focus_lines() -> str:
    return adb("shell", "dumpsys", "window")


def app_focused() -> bool:
    out = focus_lines()
    return any("mCurrentFocus" in ln and PKG in ln for ln in out.splitlines())


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--no-restart", action="store_true")
    parser.add_argument("--timeout", type=float, default=20)
    args = parser.parse_args()

    started = time.time()
    if not args.no_restart:
        adb("shell", "am", "force-stop", PKG)
        adb("shell", "am", "start", "-n", ACTIVITY)

    deadline = started + args.timeout
    while time.time() < deadline:
        if app_focused():
            elapsed = time.time() - started
            print(f"READY pkg={PKG} in {elapsed:.1f}s")
            return 0
        time.sleep(0.5)

    print(f"NOT_READY pkg={PKG} after {args.timeout:.0f}s")
    out = focus_lines()
    for line in out.splitlines():
        if "mCurrentFocus" in line:
            print("FOCUS=" + line.strip())
            break
    return 1


if __name__ == "__main__":
    sys.exit(main())
