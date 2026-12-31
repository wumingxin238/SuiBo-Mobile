"""Build Android launcher PNGs from the desktop SuiBo icon.

Run from the repository root with Pillow installed:
    python scripts/make_icons.py
"""
from pathlib import Path

from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "design" / "desktop-icon.png"
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def circular_icon(master: Image.Image, size: int) -> Image.Image:
    canvas = master.resize((size, size), Image.Resampling.LANCZOS).convert("RGBA")
    mask = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(mask).ellipse((2, 2, size * 4 - 3, size * 4 - 3), fill=255)
    canvas.putalpha(mask.resize((size, size), Image.Resampling.LANCZOS))
    return canvas


def main() -> None:
    master = Image.open(SOURCE).convert("RGBA")
    for density, size in DENSITIES.items():
        folder = ROOT / "app" / "src" / "main" / "res" / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        master.resize((size, size), Image.Resampling.LANCZOS).save(folder / "ic_launcher.png")
        circular_icon(master, size).save(folder / "ic_launcher_round.png")
    print("SuiBo launcher icons written for:", ", ".join(DENSITIES))


if __name__ == "__main__":
    main()
