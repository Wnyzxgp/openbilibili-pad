"""把原生 iconfont.ttf 的字形渲染成带码点的对照图，便于人工认图标。

用法：python tools/render_iconfont_sheet.py
输出：tools/_tmp/iconfont_sheet_1.png / _2.png / _3.png
"""

import os
import sys

from PIL import Image, ImageDraw, ImageFont

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

TTF = r"E:\AndroidApps\OpenBilibili\tools\_tmp\iconfont.ttf"
CP_FILE = r"E:\AndroidApps\OpenBilibili\tools\_tmp\iconfont_cps.txt"
OUT_DIR = r"E:\AndroidApps\OpenBilibili\tools\_tmp"

CELL = 96
COLS = 12
ROWS_PER_SHEET = 8
LABEL_H = 26


def main() -> int:
    codepoints = [int(line, 16) for line in open(CP_FILE, encoding="utf-8") if line.strip()]
    print("glyphs:", len(codepoints))
    icon_font = ImageFont.truetype(TTF, 56)
    label_font = ImageFont.truetype("arial.ttf", 14)

    per_sheet = COLS * ROWS_PER_SHEET
    sheets = (len(codepoints) + per_sheet - 1) // per_sheet
    for s in range(sheets):
        chunk = codepoints[s * per_sheet:(s + 1) * per_sheet]
        rows = (len(chunk) + COLS - 1) // COLS
        img = Image.new("RGB", (COLS * CELL, rows * (CELL + LABEL_H)), "white")
        draw = ImageDraw.Draw(img)
        for i, cp in enumerate(chunk):
            r, c = divmod(i, COLS)
            x = c * CELL
            y = r * (CELL + LABEL_H)
            draw.rectangle([x, y, x + CELL - 1, y + CELL + LABEL_H - 1], outline="#dddddd")
            try:
                draw.text((x + CELL // 2, y + CELL // 2), chr(cp), font=icon_font,
                          fill="black", anchor="mm")
            except Exception as exc:  # noqa: BLE001
                print("render fail", hex(cp), exc)
            draw.text((x + CELL // 2, y + CELL + LABEL_H // 2), f"{cp:04x}",
                      font=label_font, fill="#666666", anchor="mm")
        path = os.path.join(OUT_DIR, f"iconfont_sheet_{s + 1}.png")
        img.save(path)
        print("saved", path, img.size)
    return 0


if __name__ == "__main__":
    sys.exit(main())
