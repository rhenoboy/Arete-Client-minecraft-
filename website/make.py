#!/usr/bin/env python3
"""Makes the pictures of the website from the files in `shots` and the landscapes of the launcher.

Needs: pip install pillow
Run from anywhere: python3 website/make.py
"""
import pathlib
import shutil

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "website/public"
SHOTS = ROOT / "website/shots"
ART = ROOT / "data/arete/versions/art"
# Which part stays when a picture has another shape than the screens in the page: 0 is the left or the top, 1 the right or the bottom
CUTS = {
    "wardrobe": 0.5, "title": 0.0, "crystal": 0.5, "dragon": 0.5, "launcher": 0.6,
    "rblx-lake": 0.5, "rblx-canyon": 0.5, "rblx-city": 0.5, "dc-overview": 0.5, "dc-colors": 0.5,
}
SIZE = (1280, 800)


def cut(source, name, place):
    image = Image.open(source).convert("RGB")
    width = min(image.width, image.height * 1.6)
    height = width / 1.6
    x, y = (image.width - width) * place, (image.height - height) * place
    image.resize(SIZE, Image.LANCZOS, box=(x, y, x + width, y + height)).save(OUT / f"img/{name}.webp", quality=86, method=6)


def main():
    shutil.rmtree(OUT / "img", ignore_errors=True)
    (OUT / "img").mkdir(parents=True)
    for name, place in CUTS.items():
        cut(SHOTS / f"{name}.jpg", name, place)
    cut(ART / "26.4.1.jpg", "ice", 0.5)


if __name__ == "__main__":
    main()
