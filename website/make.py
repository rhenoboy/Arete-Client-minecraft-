#!/usr/bin/env python3
"""Makes the pictures and fonts of the website from the files of the launcher.

Needs: pip install pillow fonttools brotli
Run from anywhere: python3 website/make.py
"""
import pathlib
import shutil

from fontTools import subset
from PIL import Image, ImageFilter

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


def glow(image, name, blur):
    """A soft version for behind the text. Blurred here, so the browser does not have to."""
    image.resize((64, 36), Image.BOX).filter(ImageFilter.GaussianBlur(blur)).save(OUT / f"img/{name}-glow.webp", quality=90)


def main():
    (OUT / "img").mkdir(parents=True, exist_ok=True)
    (OUT / "fonts").mkdir(exist_ok=True)
    for version in VERSIONS:
        picture(ART / f"{version}.jpg", version)
        image = Image.open(ART / f"{version}.jpg").convert("RGB")
        side = image.height
        left = (image.width - side) // 2
        image.crop((left, 0, left + side, side)).resize((144, 144), Image.LANCZOS).save(OUT / f"img/{version}-round.webp", quality=82)
        glow(image, version, 5)
    picture(ROOT / "ingame/scenes/default.jpg", "lake")
    glow(Image.open(ROOT / "ingame/scenes/default.jpg").convert("RGB"), "lake", 1.5)
    picture(ROOT / "ingame/scenes/26.1.2.jpg", "cherry")
    for shot in sorted((ROOT / "website/shots").glob("*.jpg")):
        picture(shot, shot.stem, (1600, 800))
    shutil.copy(APP / "icons/64x64.png", OUT / "favicon.png")
    for weight in ("Medium", "SemiBold", "WideBold"):
        options = subset.Options(flavor="woff2", layout_features=["*"])
        font = subset.load_font(FONTS / f"GoogleSansFlex-{weight}.ttf", options)
        cutter = subset.Subsetter(options)
        cutter.populate(unicodes=[*range(0x20, 0x7F), *range(0xA0, 0x180), 0x2013, 0x2018, 0x2019, 0x201C, 0x201D, 0x2026])
        cutter.subset(font)
        subset.save_font(font, OUT / f"fonts/{weight}.woff2", options)
    shutil.copy(FONTS / "OFL.txt", OUT / "fonts/OFL.txt")


if __name__ == "__main__":
    main()
