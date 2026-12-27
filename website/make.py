#!/usr/bin/env python3
"""Makes the pictures and fonts of the website from the files of the launcher.

Needs: pip install pillow fonttools brotli numpy scipy
Run from anywhere: python3 website/make.py
"""
import pathlib
import shutil

import numpy as np
from fontTools import subset
from PIL import Image, ImageFilter
from scipy import ndimage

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
    pixels = np.asarray(image).astype(int)
    r, g, b = pixels[..., 0], pixels[..., 1], pixels[..., 2]
    light, color = pixels.mean(2), pixels.max(2) - pixels.min(2)
    rule, horizon = SKY[name]
    sky = ndimage.median_filter(rule(r, g, b, light, color).astype("uint8"), 7) > 0
    sky[horizon:] = False
    # Sky touches the top and land touches the bottom, so a light spot in a tree and a dark cloud are neither
    parts, _ = ndimage.label(sky)
    land = ~np.isin(parts, np.setdiff1d(parts[2], 0))
    parts, _ = ndimage.label(land)
    land = np.isin(parts, np.setdiff1d(parts[-1], 0))
    image.putalpha(Image.fromarray((land * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(0.8)))
    for width in widths:
        size = (width, round(image.height * width / image.width))
        image.resize(size, Image.LANCZOS).save(OUT / f"img/{name}-front-{width}.webp", quality=80, method=4)


# What counts as sky in a picture, by color, and the row where the sky surely ends
SKY = {
    "26.3": (lambda r, g, b, light, color: (light > 150) & (r - b < 70) & (color < 75), 770),
    "26.1.2": (lambda r, g, b, light, color: (light > 168) & (color < 60), 720),
    "1.21.11": (lambda r, g, b, light, color: (b >= g - 2) & (light > 105), 560),
    "1.8.9": (lambda r, g, b, light, color: (b >= g - 4) & (b > 95) & (light > 110), 620),
    "lake": (lambda r, g, b, light, color: (b > 105) & (r - b < 75) & (light > 126), 470),
}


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
    for name in ("26.3", "26.1.2", "1.21.11", "1.8.9"):
        front(ART / f"{name}.jpg", name)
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
