#!/usr/bin/env python3
"""生成 PWA 图标（192 / 512 / maskable-512）。

输出到 frontend/public/icons/。画法：主题色圆角底 + 白色「问」字。
重新生成：python scripts/make-pwa-icons.py
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "frontend" / "public" / "icons"
BG = "#a8352e"
FG = "#ffffff"
FONT_CANDIDATES = [
    r"C:\Windows\Fonts\msyhbd.ttc",
    "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc",
    "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc",
]


def pick_font() -> str:
    for f in FONT_CANDIDATES:
        if Path(f).exists():
            return f
    raise SystemExit("找不到带中文的粗体字体")


def make(size: int, path: Path, maskable: bool = False, font_path: str = "") -> None:
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    radius = 0 if maskable else int(size * 0.22)
    d.rounded_rectangle([0, 0, size, size], radius=radius, fill=BG)
    font = ImageFont.truetype(font_path, int(size * (0.44 if maskable else 0.52)), index=0)
    d.text((size / 2, size / 2), "问", font=font, fill=FG, anchor="mm")
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)
    print(f"{path.name:26s} {path.stat().st_size:>7d} bytes")


def main() -> None:
    font = pick_font()
    make(192, OUT / "icon-192.png", font_path=font)
    make(512, OUT / "icon-512.png", font_path=font)
    make(512, OUT / "icon-maskable-512.png", maskable=True, font_path=font)


if __name__ == "__main__":
    main()
