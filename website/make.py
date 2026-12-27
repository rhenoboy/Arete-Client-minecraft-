#!/usr/bin/env python3
"""Makes the pictures and fonts of the website from the files of the launcher.

Needs: pip install pillow fonttools brotli
Run from anywhere: python3 website/make.py
"""
import pathlib
import shutil

from fontTools import subset
from PIL import Image, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "website/public"
ART = ROOT / "data/arete/versions/art"
APP = ROOT / "packages/oneclient_app"
FONTS = APP / "assets/fonts/GoogleSansFlex"
VERSIONS = ["26.4.1", "26.3", "26.2", "26.1.2", "1.21.11", "1.21.1", "1.8.9"]


def picture(source, name, widths=(1920, 960)):
    image = Image.open(source).convert("RGB")
    for width in widths:
        size = (width, round(image.height * width / image.width))
        image.resize(size, Image.LANCZOS).save(OUT / f"img/{name}-{width}.webp", quality=80, method=6)


def front(source, name, widths=(1920, 960)):
    """The land without its sky. The page puts it over the picture, with a big word in between."""
    image = Image.open(source).convert("RGB")
    r, g, b = image.split()
    rule = SKY[name]
    sky = Image.frombytes("L", image.size, bytes(255 if rule(*pixel) else 0 for pixel in zip(r.tobytes(), g.tobytes(), b.tobytes())))
    sky = sky.filter(ImageFilter.MedianFilter(5))
    # Only what touches the top is sky, not a light spot in the land
    for x in range(0, sky.width, 20):
        if sky.getpixel((x, 2)) == 255:
            ImageDraw.floodfill(sky, (x, 2), 128)
    land = sky.point(lambda value: 0 if value == 128 else 255)
    clear, horizon = EDGES[name]
    land.paste(0, (0, 0, clear[0], clear[1]))
    land.paste(255, (0, horizon, land.width, land.height))
    image.putalpha(land.filter(ImageFilter.GaussianBlur(0.8)))
    for width in widths:
        size = (width, round(image.height * width / image.width))
        image.resize(size, Image.LANCZOS).save(OUT / f"img/{name}-front-{width}.webp", quality=80, method=6)


# What counts as sky in a picture, by color
SKY = {
    "1.8.9": lambda r, g, b: b >= g - 4 and b > 95 and r + g + b > 330,
    "lake": lambda r, g, b: b > 105 and r - b < 75 and r + g + b > 380,
}
# Clouds that were missed: nothing left of x and above y is land. And below the horizon nothing is sky
EDGES = {"1.8.9": ((1920, 254), 620), "lake": ((1290, 225), 470)}


def main():
    (OUT / "img").mkdir(parents=True, exist_ok=True)
    (OUT / "fonts").mkdir(exist_ok=True)
    for version in VERSIONS:
        picture(ART / f"{version}.jpg", version)
        image = Image.open(ART / f"{version}.jpg").convert("RGB")
        side = image.height
        left = (image.width - side) // 2
        image.crop((left, 0, left + side, side)).resize((144, 144), Image.LANCZOS).save(OUT / f"img/{version}-round.webp", quality=82)
    picture(ROOT / "ingame/scenes/default.jpg", "lake")
    front(ART / "1.8.9.jpg", "1.8.9")
    front(ROOT / "ingame/scenes/default.jpg", "lake")
    picture(ROOT / "ingame/scenes/26.1.2.jpg", "cherry")
    for shot in sorted((ROOT / "website/shots").glob("*.jpg")):
        picture(shot, shot.stem, (1920, 960) if shot.stem == "title" else (1600, 800))
    shutil.copy(APP / "icons/64x64.png", OUT / "favicon.png")
    for weight in ("WideBold",):
        options = subset.Options(flavor="woff2", layout_features=["*"])
        font = subset.load_font(FONTS / f"GoogleSansFlex-{weight}.ttf", options)
        cutter = subset.Subsetter(options)
        cutter.populate(unicodes=[*range(0x20, 0x7F), *range(0xA0, 0x180), 0x2013, 0x2018, 0x2019, 0x201C, 0x201D, 0x2026])
        cutter.subset(font)
        subset.save_font(font, OUT / f"fonts/{weight}.woff2", options)
    shutil.copy(FONTS / "OFL.txt", OUT / "fonts/OFL.txt")


if __name__ == "__main__":
    main()
