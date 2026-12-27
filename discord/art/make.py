#!/usr/bin/env python3
"""Draws the moving banner of every channel and the icons the bot uses in its messages.

A banner is a real Minecraft picture from data/arete/versions/art behind the rounded steps of
the launcher. The dot of the logo hops down the steps and back up.

Needs: pip install pillow cairosvg, and ffmpeg.
Run from anywhere: python3 discord/art/make.py [banner ...]
The icons are from Lucide (https://lucide.dev), see icons/LICENSE.
"""
import base64
import io
import json
import math
import pathlib
import subprocess
import sys

import cairosvg
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent.parent
PUBLIC = HERE.parent / "public"
PHOTOS = ROOT / "data/arete/versions/art"
FONT = ROOT / "packages/oneclient_app/assets/fonts/GoogleSansFlex/GoogleSansFlex-WideBold.ttf"
GOLD, CREAM = "#F4B942", "#FBF6EA"

W, H, S = 960, 240, 2  # size, and how much bigger it is drawn
FPS, SECONDS = 25, 3.6
STEPS = [(500, 72), (604, 128), (708, 184)]  # where every step ends, and how high it is
EDGE, ROUND = 396, 24
BALL = 13

# name: title, color, picture, and which part of it (middle x and y, and zoom)
BANNERS = {
    "welcome": ("Welcome", "#7A4A2B", "26.3", 0.62, 0.52, 1.0),
    "rules": ("Rules", "#47632F", "1.8.9", 0.55, 0.62, 1.15),
    "roles": ("Your pings", "#7B4A72", "26.1.2", 0.45, 0.62, 1.15),
    "announcements": ("News", "#4B5488", "26.4.1", 0.40, 0.60, 1.05),
    "releases": ("Releases", "#934A28", "1.21.1", 0.45, 0.45, 1.0),
    "safe": ("Is it safe?", "#1F6660", "1.21.11", 0.62, 0.52, 1.1),
    "general": ("General", "#3F6B52", "1.8.9", 0.70, 0.40, 1.5),
    "screenshots": ("Screenshots", "#7D5C1B", "26.2", 0.62, 0.60, 1.05),
    "ideas": ("Ideas", "#6A4E8C", "default", 0.70, 0.60, 1.4),
    "help": ("Help", "#2F5F8A", "1.21.11", 0.72, 0.30, 1.3),
    "bugs": ("Bug reports", "#8B3A34", "26.3", 0.75, 0.75, 1.6),
}


def icon(name, color, size):
    svg = (HERE / f"icons/{name}.svg").read_text().replace("currentColor", color)
    data = cairosvg.svg2png(bytestring=svg.encode(), output_width=size, output_height=size)
    return Image.open(io.BytesIO(data)).convert("RGBA")


def photo(name, x, y, zoom):
    image = Image.open(PHOTOS / f"{name}.jpg").convert("RGB")
    # The part right of the panel is what people see, so the picture is only as wide as that
    width, height = (W - EDGE) * S, H * S
    scale = zoom * width / image.width
    image = image.resize((round(image.width * scale), round(image.height * scale)), Image.LANCZOS)
    left = min(max(round(image.width * x - width / 2), 0), image.width - width)
    top = min(max(round(image.height * y - height / 2), 0), image.height - height)
    return image.crop((left, top, left + width, top + height))


def steps_mask():
    """The panel with its steps, every corner round, also the inner ones."""
    mask = Image.new("L", (W * S, H * S), 0)
    draw = ImageDraw.Draw(mask)
    draw.rectangle((0, 0, EDGE * S, H * S), fill=255)
    for right, top in STEPS:
        draw.rectangle((0, top * S, right * S, H * S), fill=255)
    # Blurring and cutting at the middle rounds inner and outer corners alike
    big = Image.new("L", (W * S + 400, H * S + 400), 0)
    big.paste(mask.crop((0, 0, W * S, 1)).resize((W * S, 200)), (200, 0))
    big.paste(mask.crop((0, H * S - 1, W * S, H * S)).resize((W * S, 200)), (200, H * S + 200))
    big.paste(mask, (200, 200))
    big.paste(255, (0, 0, 200, H * S + 400))
    big = big.filter(ImageFilter.GaussianBlur(ROUND * S / 2.2)).point(lambda v: min(255, max(0, (v - 128) * 14 + 128)))
    return big.crop((200, 200, 200 + W * S, 200 + H * S))


def background(name):
    title, color, picture, x, y, zoom = BANNERS[name]
    image = Image.new("RGB", (W * S, H * S), color)
    image.paste(photo(picture, x, y, zoom), (EDGE * S, 0))
    mask = steps_mask()
    shadow = mask.filter(ImageFilter.GaussianBlur(14 * S)).point(lambda v: v * 0.45)
    image.paste("#17151A", (0, 0), shadow)
    image.paste(color, (0, 0), mask)

    draw = ImageDraw.Draw(image)
    middle, radius = (84 * S, 120 * S), 40 * S
    draw.ellipse((middle[0] - radius, middle[1] - radius, middle[0] + radius, middle[1] + radius), fill="#17151A")
    drawing = icon(name, GOLD, 40 * S)
    image.paste(drawing, (middle[0] - 20 * S, middle[1] - 20 * S), drawing)
    font = ImageFont.truetype(str(FONT), 41 * S)
    draw.text((146 * S, 120 * S), title, font=font, fill=CREAM, anchor="lm")
    return image


def ball(t):
    """Middle of the dot and how flat it is, at t from 0 to 1. It hops down and back up."""
    xs = [(before + right) / 2 for before, (right, _) in zip([EDGE] + [s[0] for s in STEPS], STEPS)]
    ys = [top - BALL for _, top in STEPS]
    stops = [0, 1, 2, 1, 0]
    hop = t * 4
    i = min(int(hop), 3)
    a, b, u = stops[i], stops[i + 1], hop - i
    rest = 0.26  # part of every hop that it stays on the ground
    ground = math.sin(math.pi * min(1, (u + rest / 2) / rest if u < rest / 2 else (u - 1 + rest / 2) / rest if u > 1 - rest / 2 else 0))
    v = min(1, max(0, (u - rest / 2) / (1 - rest)))
    peak = 30 if b > a else 34
    height = ys[a] + (ys[b] - ys[a]) * v - (peak * 4 * v * (1 - v)) - abs(ys[b] - ys[a]) * 2 * v * (1 - v)
    return xs[a] + (xs[b] - xs[a]) * v, height, 0.22 * ground


def frame(still, t):
    x, y, flat = ball(t)
    image = still.copy()
    wide, high = BALL * (1 + flat * 0.7), BALL * (1 - flat)
    y += BALL - high
    ImageDraw.Draw(image).ellipse([v * S for v in (x - wide, y - high, x + wide, y + high)], fill=GOLD)
    return image


def banner(name):
    still = background(name)
    count = round(FPS * SECONDS)
    small = still.resize((W, H), Image.LANCZOS)
    encoder = subprocess.Popen(
        ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
         "-lavfi", "split[a][b];[a]palettegen=stats_mode=full[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle",
         str(PUBLIC / f"banner-{name}.gif")], stdin=subprocess.PIPE)
    box = (EDGE - 20, 0, STEPS[-1][0] + 20, H)  # only this part moves
    part = still.crop([v * S for v in box])
    for i in range(count):
        x, y, _ = ball(i / count)
        moving = frame(still, i / count).crop([v * S for v in box]).resize((box[2] - box[0], box[3] - box[1]), Image.BOX)
        base = small.copy()
        around = [round(v) for v in (x - 24, y - 22, x + 24, y + 22)]
        around[1] = max(0, around[1])
        base.paste(moving.crop((around[0] - box[0], around[1], around[2] - box[0], around[3])), around[:2])
        encoder.stdin.write(base.tobytes())
    encoder.stdin.close()
    if encoder.wait():
        raise SystemExit(f"ffmpeg could not write {name}")


def emoji():
    """The gold icons on the buttons, in one file: the bot may only do so many requests."""
    icons = {}
    for file in (HERE / f"icons/{name}.svg" for name in ("announcements", "help", "releases")):
        image = Image.new("RGBA", (128, 128))
        drawing = icon(file.stem, GOLD, 116)
        image.paste(drawing, (6, 6), drawing)
        data = io.BytesIO()
        image.save(data, "PNG")
        icons[file.stem] = base64.b64encode(data.getvalue()).decode()
    (PUBLIC / "icons.json").write_text(json.dumps(icons, indent=0) + "\n")


if __name__ == "__main__":
    PUBLIC.mkdir(exist_ok=True)
    for banner_name in sys.argv[1:] or BANNERS:
        banner(banner_name)
    emoji()
