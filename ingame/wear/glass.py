#!/usr/bin/env python3
"""Draws everything of soft glass: the skin that only Arete players see, wings and a cape: `python3 glass.py`.

Needs numpy and Pillow. No pixels here: the pictures are fine and Minecraft may smooth them, see the `.mcmeta` next to
each. The light that moves over the glass is drawn by the game itself, so it never jumps from one picture to the next.
"""
import json
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ASSETS = Path(__file__).parent.parent / "src/main/resources/assets/arete"
OUT = ASSETS / "textures/wear/glass"
FINE = 8
MILK, PINK, ICE = (np.array(c, float) for c in ((250, 247, 252), (255, 158, 190), (226, 236, 255)))


def save(name, color, alpha):
    OUT.mkdir(parents=True, exist_ok=True)
    image = np.dstack([color, np.clip(alpha, 0, 1) * 255]).clip(0, 255).astype(np.uint8)
    Image.fromarray(image).save(OUT / f"{name}.png")
    (OUT / f"{name}.png.mcmeta").write_text(json.dumps({"texture": {"blur": True, "clamp": True}}) + "\n")


def mix(a, b, part):
    part = np.clip(part, 0, 1)[..., None]
    return a * (1 - part) + b * part


def soft(x):
    x = np.clip(x, 0, 1)
    return x * x * (3 - 2 * x)


def logo(wide, blur=.6):
    mark = Image.open(ASSETS / "icon/logo.png").convert("RGBA").getchannel("A")
    mark = mark.crop(mark.getbbox())
    mark = mark.resize((wide, round(wide * mark.height / mark.width)), Image.LANCZOS)
    big = Image.new("L", (mark.width + 16, mark.height + 16))
    big.paste(mark, (8, 8))
    return np.asarray(big.filter(ImageFilter.GaussianBlur(blur)), float) / 255


def put(field, mark, x, y):
    """Lays the mark on a field of zeros, with its middle at x, y."""
    h, w = mark.shape
    top, left = round(y - h / 2), round(x - w / 2)
    field[top:top + h, left:left + w] = np.maximum(field[top:top + h, left:left + w], mark)
    return field


def faces(slim):
    """Every side of every box of the player: its part of the picture and its size."""
    arm = 3 if slim else 4
    for name, inner, outer, (w, h, d) in (
            ("head", (0, 0), (32, 0), (8, 8, 8)), ("body", (16, 16), (16, 32), (8, 12, 4)), ("arm", (40, 16), (40, 32), (arm, 12, 4)),
            ("arm", (32, 48), (48, 48), (arm, 12, 4)), ("leg", (0, 16), (0, 32), (4, 12, 4)), ("leg", (16, 48), (0, 48), (4, 12, 4))):
        for (u, v), over in ((inner, False), (outer, True)):
            for side, left, top, wide, high in (("top", u + d, v, w, d), ("bottom", u + d + w, v, w, d), ("right", u, v + d, d, h),
                                                ("front", u + d, v + d, w, h), ("left", u + d + w, v + d, d, h),
                                                ("back", u + 2 * d + w, v + d, w, h)):
                b, a = (np.mgrid[0:high * FINE, 0:wide * FINE] + .5) / FINE
                yield name, over, side, np.s_[top * FINE:(top + high) * FINE, left * FINE:(left + wide) * FINE], a, b, wide, high


def skin(slim):
    """Milky glass with a pink light inside. Never very thin: everybody has to see that somebody is there."""
    color = np.full((64 * FINE, 64 * FINE, 3), MILK)
    alpha = np.zeros((64 * FINE, 64 * FINE))
    for name, over, side, at, a, b, wide, high in faces(slim):
        edge = np.minimum(np.minimum(a, wide - a), np.minimum(b, high - b))
        rim = np.exp(-(edge / .28) ** 2)
        if over:
            # A thin shell around it, that you only see at its edges
            alpha[at] = {"head": .16, "body": .2, "arm": .14, "leg": .07}[name] + .3 * rim
            color[at] = 255
            continue
        c = np.full((*a.shape, 3), MILK)
        full = {"head": .8, "body": .78, "arm": .6, "leg": .4}[name]
        see = np.full(a.shape, full)
        if name == "body" and side in ("front", "back"):
            # A soft pane of pink light
            x, y = np.abs(a - wide / 2) - 1.5, np.abs(b - 5.6) - 3
            away = np.hypot(np.maximum(x, 0), np.maximum(y, 0))
            pink = 1 - soft(away / 2.6)
            c = mix(c, PINK, pink * .72 + .1)
        elif name == "body":
            c = mix(c, PINK, .3 * np.exp(-((b - 5.4) / 4) ** 2) + .08)
        elif name == "arm":
            c = mix(c, PINK, .2 * np.exp(-((b - 5) / 4) ** 2))
        elif name == "leg":
            c = mix(c, ICE, .5 * b / high)
            see = see + .12 * np.exp(-b / 2.5)
        elif name == "head":
            c = mix(c, PINK, .22 * soft((b - 4) / 4) if side not in ("top", "bottom") else 0 * a)
        c, see = mix(c, np.array((255, 255, 255.)), rim), see + (.92 - see) * rim * .75
        if name == "head" and side == "front":
            for middle in (2.15, 5.85):
                eye = 1 - soft((np.hypot((a - middle) / .62, (b - 4.3) / .82) - .75) / .4)
                spark = 1 - soft((np.hypot(a - middle + .2, b - 4.05) - .12) / .14)
                c, see = mix(mix(c, np.array((122, 100, 122.)), eye * .9), np.array((255, 255, 255.)), spark * eye), np.maximum(see, eye * .95)
            line = np.abs(np.hypot(a - 4, b - 5.05) - .95)
            smile = (1 - soft((line - .1) / .16)) * soft((b - 5.4) / .25)
            c, see = mix(c, np.array((150, 116, 142.)), smile * .85), np.maximum(see, smile * .9)
        if name == "body" and side == "front":
            mark = put(np.zeros(a.shape), logo(26), wide * FINE / 2, 5.4 * FINE)
            c, see = mix(c, np.array((255, 255, 255.)), mark), np.maximum(see, mark * .97)
        color[at], alpha[at] = c, see
    return color, alpha


def curve(points, steps=24):
    """A closed smooth line through the points."""
    p = np.array(points, float)
    t = np.linspace(0, 1, steps, endpoint=False)[:, None]
    out = []
    for i in range(len(p)):
        a, b, c, d = p[i - 1], p[i], p[(i + 1) % len(p)], p[(i + 2) % len(p)]
        out.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t ** 2 + (3 * b - a - 3 * c + d) * t ** 3))
    return np.vstack(out)


def wings():
    """Three smooth petals of glass on top of each other. In units of 64 x 64, as in `wings.py`."""
    size = 64 * FINE
    y, x = (np.mgrid[0:size, 0:size] + .5) / FINE
    colors, alphas, glows = [], [], []
    for shape, full in (([(1, 29), (12, 31), (27, 35), (39, 42), (43, 52), (35, 60), (23, 59), (12, 51), (4, 40)], .5),
                        ([(1, 29), (6, 15), (18, 5), (35, 1), (52, 2), (62, 8), (58, 19), (46, 30), (30, 36), (13, 35)], .52),
                        ([(1, 28), (6, 17), (15, 9), (27, 6), (37, 9), (36, 17), (26, 25), (13, 30)], .34)):
        image = Image.new("L", (size, size))
        ImageDraw.Draw(image).polygon([tuple(p * FINE) for p in curve(shape)], fill=255)
        mask = np.asarray(image.filter(ImageFilter.GaussianBlur(1.2)), float) / 255
        # How deep inside the petal, by smoothing it more and more
        deep = np.asarray(image.filter(ImageFilter.GaussianBlur(9)), float) / 255
        rim = np.clip(mask - soft((deep - .45) / .3), 0, 1)
        out = np.hypot(x - 1, y - 29) / 62
        color = mix(mix(np.full((size, size, 3), MILK), PINK, .85 * np.exp(-(out / .34) ** 2)), ICE, soft((out - .45) / .5) * .8)
        color = mix(color, np.array((255, 255, 255.)), rim)
        colors.append(color)
        alphas.append(mask * (full + .42 * rim + .1 * np.exp(-(out / .3) ** 2)))
        glows.append(mask * (.14 + .5 * rim))
    save("wings", np.concatenate(colors, 1), np.concatenate(alphas, 1))
    save("wings_glow", np.full((size, size * 3, 3), 255.), np.concatenate(glows, 1))


def cape():
    wide, high = 40 * 6, 64 * 6
    y, x = np.mgrid[0:high, 0:wide] + .5
    # Rounded corners
    r = 26
    away = np.hypot(np.maximum(np.abs(x - wide / 2) - wide / 2 + r, 0), np.maximum(np.abs(y - high / 2) - high / 2 + r, 0)) - r
    mask = np.clip(-away / 2, 0, 1)
    rim = np.exp(-(np.minimum(away, 0) / 7) ** 2)
    color = mix(mix(np.full((high, wide, 3), MILK), ICE, .8 * y / high), PINK, np.exp(-((x - wide / 2) / 78) ** 2 - ((y - 165) / 100) ** 2) * .85)
    mark = put(np.zeros((high, wide)), logo(118, 1), wide / 2, 160)
    color = mix(mix(color, np.array((255, 255, 255.)), rim), np.array((255, 255, 255.)), mark)
    save("cape", color, mask * np.maximum(.6 + .35 * rim, mark * .97))
    save("cape_glow", np.full((high, wide, 3), 255.), mask * (.3 + .5 * rim + .6 * mark))


if __name__ == "__main__":
    save("skin_wide", *skin(False))
    save("skin_slim", *skin(True))
    wings()
    cape()
    save("plain", np.full((8, 8, 3), 255.), np.ones((8, 8)))
    b, a = (np.mgrid[0:64, 0:64] + .5) / 32 - 1
    save("light", np.full((64, 64, 3), 255.), np.clip(1 - np.hypot(a, b), 0, 1) ** 2.2)
