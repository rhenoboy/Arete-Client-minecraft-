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


def inside(slim):
    """What is in the glass: only the edges of the boxes, so that you see that they are hollow."""
    alpha = np.zeros((64 * FINE, 64 * FINE))
    for name, over, side, at, a, b, wide, high in faces(slim):
        edge = np.minimum(np.minimum(a, wide - a), np.minimum(b, high - b))
        if not over:
            alpha[at] = .12 + .22 * np.exp(-(edge / .3) ** 2)
        elif name != "head":
            alpha[at] = .2 * np.exp(-(edge / .22) ** 2)
    return np.full((*alpha.shape, 3), 255.), alpha


def blob(a, b, x0, y0, x1, y1, blur):
    """A bar from one point to the other with soft sides, 0 to 1."""
    dx, dy = x1 - x0, y1 - y0
    t = np.clip(((a - x0) * dx + (b - y0) * dy) / max(1e-6, dx * dx + dy * dy), 0, 1)
    return np.exp(-(np.hypot(a - x0 - t * dx, b - y0 - t * dy) / blur) ** 2.5)


def skin(slim):
    """Flat milky glass. The body has a window that lets more through, and the legs are nearly clear."""
    white, grey = np.array((255, 252, 250.)), np.array((142, 135, 128.))
    color = np.full((64 * FINE, 64 * FINE, 3), white)
    alpha = np.zeros((64 * FINE, 64 * FINE))
    for name, over, side, at, a, b, wide, high in faces(slim):
        if over:
            continue
        edge = np.minimum(np.minimum(a, wide - a), np.minimum(b, high - b))
        rim = np.exp(-(edge / .3) ** 2)
        c = np.full((*a.shape, 3), white)

        def window(x, y, w, h, blur):
            return 1 - soft(np.hypot(np.maximum(np.abs(a - x) - w / 2, 0), np.maximum(np.abs(b - y) - h / 2, 0)) / blur)
        if name == "head":
            see = np.full(a.shape, .9)
            c = c * .975
            if side == "front":
                # Grey and vague, as if the face is behind the milk
                marks = [(2.75, 4.5, 2.95, 5.5, .55, .85), (3.1, 5.6, 4.1, 6.2, .42, .5), (6.0, 4.5, 5.95, 5.9, .46, .9),
                         (5.8, 6.1, 5.0, 6.5, .36, .5), (4.1, 6.3, 5.0, 6.5, .22, .22), (1.6, 5.4, 2.0, 5.6, .4, .3), (7.5, 5.5, 7.5, 5.8, .25, .25),
                         (1.1, 1.5, 3.1, 1.6, .45, .17), (3.2, 1.9, 3.2, 2.5, .35, .15), (1.2, 2.8, 2.0, 3.1, .4, .1)]
                for x0, y0, x1, y1, blur, dark in marks:
                    c = mix(c, grey, blob(a, b, x0, y0, x1, y1, blur) * dark)
        elif name == "body":
            see = np.full(a.shape, .79)
            if side in ("front", "back"):
                hole = window(wide / 2 - .3, 4.9, 2.9, 6.6, 1)
                see = see - .24 * hole
                c = mix(c, np.array((250, 222, 224.)), hole)
        elif name == "arm":
            hole = window(wide / 2, high / 2 + .5, wide - 2.2, high - 3.4, 1)
            see = .79 - .17 * hole
        else:
            # Smoke in the front, more light on the sides
            hole = window(wide / 2, high / 2, wide - 1.5, high - 1.6, .7)
            front = side in ("front", "back")
            c = mix(np.full((*a.shape, 3), (214, 206, 206.)), np.array((112, 104, 104.) if front else (190, 183, 183.)), hole)
            see = .34 + .04 * hole + .12 * np.exp(-b / 1.2)
        color[at], alpha[at] = mix(c, white, rim * .8), see + (.95 - see) * rim * (.3 if name == "leg" else .5)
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
    for arms in ("wide", "slim"):
        save(f"skin_{arms}", *skin(arms == "slim"))
        save(f"inside_{arms}", *inside(arms == "slim"))
    wings()
    cape()
    save("plain", np.full((8, 8, 3), 255.), np.ones((8, 8)))
    b, a = (np.mgrid[0:64, 0:64] + .5) / 32 - 1
    save("light", np.full((64, 64, 3), 255.), np.clip(1 - np.hypot(a, b), 0, 1) ** 2.2)
