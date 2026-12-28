#!/usr/bin/env python3
"""Draws the special skins that only Arete players see: `python3 skins.py`. Needs numpy and Pillow.

Every skin is a set of frames of 128 x 128 pixels, twice as fine as a normal skin, for wide and for slim arms. The light
runs over the whole body, so every pixel is worked out from its place on the player.
"""
from pathlib import Path
import numpy as np
from PIL import Image
from capes import ASSETS, TURN

FRAMES, FINE = 24, 2
OUT = ASSETS / "textures/wear/skins"


def boxes(slim):
    """Every box of the model: where it is in the picture, how big, where on the player, and if it is the outer layer."""
    arm = 3 if slim else 4
    one = {"head": (0, 0, 8, 8, 8, -4, -8), "body": (16, 16, 8, 12, 4, -4, 0), "right": (40, 16, arm, 12, 4, -4 - arm, 0),
           "left": (32, 48, arm, 12, 4, 4, 0), "right_leg": (0, 16, 4, 12, 4, -4, 12), "left_leg": (16, 48, 4, 12, 4, 0, 12)}
    over = {"head": (32, 0), "body": (16, 32), "right": (40, 32), "left": (48, 48), "right_leg": (0, 32), "left_leg": (0, 48)}
    for name, (u, v, w, h, d, x, y) in one.items():
        yield name, False, (u, v), (w, h, d), (x, y)
        yield name, True, over[name], (w, h, d), (x, y)


def faces(slim):
    """Every side of every box: the part of the picture, how big it is, and where each pixel is on the player."""
    for name, outer, (u, v), (w, h, d), (x, y) in boxes(slim):
        for side, left, top, wide, high in (("top", u + d, v, w, d), ("bottom", u + d + w, v, w, d), ("right", u, v + d, d, h),
                                            ("front", u + d, v + d, w, h), ("left", u + d + w, v + d, d, h),
                                            ("back", u + 2 * d + w, v + d, w, h)):
            b, a = (np.mgrid[0:high * FINE, 0:wide * FINE] + .5) / FINE
            place = {"top": (x + a, y + 0 * a, d / 2 - b), "bottom": (x + a, y + h + 0 * a, d / 2 - b),
                     "right": (x + 0 * a, y + b, d / 2 - a), "front": (x + a, y + b, -d / 2 + 0 * a),
                     "left": (x + w + 0 * a, y + b, a - d / 2), "back": (x + w - a, y + b, d / 2 + 0 * a)}[side]
            at = np.s_[top * FINE:(top + high) * FINE, left * FINE:(left + wide) * FINE]
            yield name, outer, side, at, (a, b, wide, high), place


def mix(a, b, part):
    part = np.clip(part, 0, 1)[..., None]
    return a * (1 - part) + np.array(b, float) * part


def outlined(mask):
    grown = np.pad(mask, 1)
    return (grown[:-2, 1:-1] | grown[2:, 1:-1] | grown[1:-1, :-2] | grown[1:-1, 2:]) & ~mask


def logo(wide):
    mark = Image.open(ASSETS / "icon/logo.png").convert("RGBA").getchannel("A")
    mark = mark.crop(mark.getbbox())
    return np.asarray(mark.resize((wide, round(wide * mark.height / mark.width)), Image.BOX)) > 118


def glass(t, slim):
    """Milky glass with something soft and pink inside. Never very thin: everybody has to see that somebody is there."""
    image = np.zeros((64 * FINE, 64 * FINE, 4))
    for name, outer, side, at, (a, b, wide, high), (x, y, z) in faces(slim):
        # Two streaks of light, a wide and a thin one, that go over the whole player from the shoulder to the feet
        way = ((x + 1.1 * y + .5 * z + 14) / 62 - t) % 1
        streak = np.clip(1 - np.abs(way - .5) / .05, 0, 1) + .6 * (np.abs(way - .6) < .012)
        edge = np.minimum(np.minimum(a, wide - a), np.minimum(b, high - b))
        if outer:
            alpha = np.where(edge < .5, .5, 0) + .3 * streak
            color = np.full((*a.shape, 3), 255.)
        else:
            color = mix(np.full((*a.shape, 3), (240., 240, 250)), (206, 226, 255), .5 + .5 * np.sin(y * .33 + x * .25 + TURN * t))
            warm = np.exp(-((x / 5) ** 2 + ((y - 5.5) / 5.5) ** 2)) if name == "body" else np.exp(-((y - 6) / 7) ** 2) * .35
            color = mix(color, (255, 128, 180), warm * (.95 + .1 * np.sin(TURN * t)))
            # Cut like a gem: one half of every side catches more light
            cut = a / wide + b / high < 1
            color = mix(color, (255, 255, 255), cut * .38)
            alpha = .7 + .06 * cut - .2 * warm * (name == "body") + .3 * streak
            color = mix(color, (255, 255, 255), streak)
            alpha = np.where(edge < .5, .92, alpha)
            color = mix(color, (255, 255, 255), (edge < .5) * .85)
        if name == "head" and side == "front" and not outer:
            for eye, inside in ((1, 2), (6, 5)):
                for column, tint in ((eye, (255, 255, 255)), (inside, (190, 92, 150))):
                    on = (np.floor(a) == column) & (np.floor(b) == 4)
                    color[on], alpha[on] = tint, 1
            mouth = (np.floor(b) == 6) & (a > 3) & (a < 5) & (b > 6.5) | (b > 6) & (b < 6.5) & ((np.abs(a - 2.75) < .3) | (np.abs(a - 5.25) < .3))
            color[mouth], alpha[mouth] = (214, 128, 172), .95
        if name == "body" and side == "front" and outer:
            mark = logo(11)
            top, left = 7, (wide * FINE - 11) // 2 + 1
            full = np.zeros(a.shape, bool)
            full[top:top + mark.shape[0], left:left + 11] = mark
            ring = outlined(full)
            color[ring], alpha[ring] = (226, 104, 160), .8
            color[full], alpha[full] = (255, 205, 92), 1
        image[at] = np.dstack([color, np.clip(alpha, 0, 1) * 255])
    return image


if __name__ == "__main__":
    for draw in (glass,):
        for arms in ("wide", "slim"):
            folder = OUT / draw.__name__ / arms
            folder.mkdir(parents=True, exist_ok=True)
            for i in range(FRAMES):
                Image.fromarray(draw(i / FRAMES, arms == "slim").clip(0, 255).astype(np.uint8)).save(folder / f"{i}.png")
