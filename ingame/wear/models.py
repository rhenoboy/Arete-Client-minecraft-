#!/usr/bin/env python3
"""Makes the crowns, animals and small things that players wear: `python3 models.py`. Needs numpy and Pillow.

A model is a set of parts that can move, each with boxes in pixels of the skin (16 is one block). As in Minecraft y goes
down and z goes to the back. A box has one color of the palette. Colors that end in `*` give light.
"""
import json
import math
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).parent.parent / "src/main/resources/assets/arete"
CELL, ACROSS = 8, 8
COLORS = {
    "gold": "e8ad37", "gold_light": "ffd366", "gold_dark": "a8741d", "gold*": "ffd366", "white*": "fffaf0",
    "leaf": "d99f2b", "velvet": "4a1f7a", "horn": "2b2430", "horn_tip*": "ff7a1f", "ruby*": "ff3d57", "sky*": "4fd2ff",
    "scale": "2c2029", "scale_light": "4a3743", "belly": "8a2a1c", "skin": "5a1518", "eye*": "ffc04d", "bone": "e6d3b8",
    "jelly*": "8fd8ff 120", "jelly_rim*": "e6f8ff 190", "jelly_heart*": "ff9adf 235", "jelly_arm*": "b9a2ff 170",
    "petal": "f79cc0", "petal_light": "ffc4da", "petal_dark": "e573a2",
    "fire*": "ffe08a", "fire_mid*": "ff9a2e", "fire_low*": "e0461f",
    "glass*": "f0eefb 140", "glass_rim*": "ffffff 225", "glass_pink*": "ffa8cc 175", "glass_blue*": "c4e0ff 150",
    "glass_heart*": "ff6fa8",
}
NAMES = list(COLORS)


def palette():
    """Every color is a field of 8 x 8 pixels that differ a little, so that flat boxes still look like Minecraft."""
    rows = math.ceil(len(NAMES) / ACROSS)
    image = np.zeros((rows * CELL, ACROSS * CELL, 4), np.uint8)
    rng = np.random.default_rng(1)
    for i, name in enumerate(NAMES):
        code, *alpha = COLORS[name].split()
        color = np.array([int(code[k:k + 2], 16) for k in (0, 2, 4)])
        shade = 1 + rng.choice([-.1, -.04, 0, 0, .05], (CELL, CELL, 1)) * (.4 if name.endswith("*") else 1)
        y, x = i // ACROSS * CELL, i % ACROSS * CELL
        image[y:y + CELL, x:x + CELL, :3] = (color * shade).clip(0, 255)
        image[y:y + CELL, x:x + CELL, 3] = int(alpha[0]) if alpha else 255
    (OUT / "textures/wear").mkdir(parents=True, exist_ok=True)
    Image.fromarray(image).save(OUT / "textures/wear/palette.png")


def part(name, at, boxes, inside=None, turn=(0, 0, 0)):
    return {"name": name, "in": inside, "at": at, "turn": [round(math.radians(a), 4) for a in turn],
            "boxes": [[*box[:6], NAMES.index(box[6]), int(box[6].endswith("*"))] for box in boxes]}


def laurel():
    """The wreath of gold leaves that Greek winners got."""
    parts = []
    for side in (-1, 1):
        for i in range(8):
            # From the back of the head to the front, in a round that fits around the hat layer
            angle = math.radians(8 + i * 21) * side
            x, z = 5.3 * math.sin(angle), 5.3 * math.cos(angle)
            for low in (0, 1):
                def leaf(a, b, high, thick, color):
                    a, b = sorted((-side * a, -side * b))
                    return (-thick, -high, a, thick, high, b, color)
                long = 1 - .25 * low
                boxes = [leaf(-.4, 1.2 * long, .65, .28, "gold_dark"), leaf(.5 * long, 2.7 * long, .95, .24, "gold" if low else "gold_light"),
                         leaf(2.7 * long, 3.5 * long, .5, .2, "gold_light"), leaf(0, 3 * long, .16, .34, "gold_dark")]
                parts.append(part(f"leaf{low}{i}", [round(x, 3), -5.9 - i * .12 + low * .9, round(z, 3)], boxes,
                                  turn=(-side * (-16 if low else 34), math.degrees(angle) - 90, 0)))
    parts.append(part("gem", [0, -6.6, -5.6], [(-.8, -.8, -.4, .8, .8, .4, "gold"), (-.45, -.45, -.6, .45, .45, -.3, "white*")],
                      turn=(0, 0, 45)))
    return parts


def crown():
    """A king's crown with horns."""
    band = [(-4.9, -2, -4.9, 4.9, 0, -4.3, "gold"), (-4.9, -2, 4.3, 4.9, 0, 4.9, "gold"),
            (-4.9, -2, -4.3, -4.3, 0, 4.3, "gold"), (4.3, -2, -4.3, 4.9, 0, 4.3, "gold"),
            (-5.1, -.5, -5.1, 5.1, 0, -4.9, "gold_dark"), (-5.1, -.5, 4.9, 5.1, 0, 5.1, "gold_dark"),
            (-5.1, -.5, -4.9, -4.9, 0, 4.9, "gold_dark"), (4.9, -.5, -4.9, 5.1, 0, 4.9, "gold_dark"),
            (-4.2, -3.4, -4.2, 4.2, -.4, 4.2, "velvet"), (-3.3, -4.4, -3.3, 3.3, -3.4, 3.3, "velvet")]
    for x in (-4.9, -2.9, -.5, 1.9, 3.9):
        high = 4.2 if x == -.5 else 3.1
        for z in (-4.9, 4.3):
            band.append((x, -high, z, x + 1, -2, z + .6, "gold_light"))
            band.append((z, -high, x, z + .6, -2, x + 1, "gold_light"))
    for a, b, y in ((3.6, 4.6, -3.9), (2.4, 3.9, -4.9), (-.01, 2.7, -5.6)):
        for s in (-1, 1):
            lo, hi = sorted((s * a, s * b))
            band += [(lo, y - .9, -.5, hi, y, .5, "gold"), (-.5, y - .9, lo, .5, y, hi, "gold")]
    parts = [part("crown", [0, -8.1, 0], band)]
    for i, (x, color) in enumerate(((-3.2, "sky*"), (0, "ruby*"), (3.2, "sky*"))):
        parts.append(part(f"gem{i}", [x, -1.25, -5.0], [(-.6, -.6, -.3, .6, .6, .3, color)], "crown", (0, 0, 45)))
    parts.append(part("top", [0, -7.6, 0], [(-.8, -.8, -.8, .8, .8, .8, "gold_light"), (-.4, -1.5, -.4, .4, -.8, .4, "white*")], "crown"))
    for s, name in ((-1, "right"), (1, "left")):
        before, size, long = "crown", 2.0, 2.7
        for i, bend in enumerate((62, 8, -16, -26, -30)):
            half = size / 2
            color = "horn_tip*" if i == 4 else "horn"
            at = [s * 4.7, -1.6, -.4] if i == 0 else [0, -long, 0]
            parts.append(part(f"{name}{i}", at, [(-half, -long - .2, -half, half, 0, half, color)], before, (-6, 0, s * bend)))
            before, size = f"{name}{i}", size * .8
    return parts


def dragon():
    """A small dragon that sits on your shoulder and looks around."""
    parts = [
        part("body", [0, 0, 0], [(-1.5, -4.2, -1.4, 1.5, -.5, 2.0, "scale"), (-1.1, -3.8, -1.7, 1.1, -.7, -1.4, "belly"),
                                 (-.3, -4.8, -.6, .3, -4.2, .3, "horn_tip*"), (-.3, -4.6, .9, .3, -4.2, 1.7, "horn_tip*"),
                                 (-1.9, -1.4, -1.9, -.7, 0, .2, "scale_light"), (.7, -1.4, -1.9, 1.9, 0, .2, "scale_light")]),
        part("neck", [0, -3.6, -.9], [(-.9, -2.8, -.9, .9, .4, .9, "scale"), (-.6, -2.5, -1.1, .6, .2, -.9, "belly"),
                                      (-.25, -2.4, .9, .25, -1.5, 1.4, "horn_tip*")], "body", (14, 0, 0)),
        part("head", [0, -2.6, 0], [(-1.4, -2.2, -1.8, 1.4, .3, 1.2, "scale"), (-1.0, -1.2, -3.9, 1.0, -.1, -1.8, "scale_light"),
                                    (-1.5, -1.5, -1.5, -1.3, -.8, -.7, "eye*"), (1.3, -1.5, -1.5, 1.5, -.8, -.7, "eye*"),
                                    (-1.2, -1.45, -1.95, -.5, -.95, -1.75, "eye*"), (.5, -1.45, -1.95, 1.2, -.95, -1.75, "eye*"),
                                    (-1.2, -3.0, .4, -.6, -1.9, 1.0, "bone"), (.6, -3.0, .4, 1.2, -1.9, 1.0, "bone"),
                                    (-1.1, -3.5, .9, -.7, -2.7, 1.9, "bone"), (.7, -3.5, .9, 1.1, -2.7, 1.9, "bone")], "neck", (-14, 0, 0)),
        part("jaw", [0, 0, -1.6], [(-.8, -.1, -2.0, .8, .4, .4, "belly")], "head"),
    ]
    for s, name in ((-1, "right"), (1, "left")):
        def side(a, b):
            return sorted((s * a, s * b))
        one, two = side(0, 3.4), side(0, 3.2)
        parts += [part(f"{name}wing", [s * 1.3, -3.8, .3], [(one[0], -.4, -.3, one[1], .3, .3, "scale_light"),
                                                           (one[0], .3, -.08, one[1], 2.9, .08, "skin")], "body"),
                  part(f"{name}tip", [s * 3.4, 0, 0], [(two[0], -.3, -.2, two[1], .2, .2, "scale_light"),
                                                      (*side(0, 2.3)[:1], .2, -.06, side(0, 2.3)[1], 2.3, .06, "belly"),
                                                      (side(2.3, 2.9)[0], .2, -.06, side(2.3, 2.9)[1], 1.2, .06, "belly")], f"{name}wing")]
    before, at, size = "body", [0, -1.4, 1.7], 1.7
    for i in range(5):
        half = size / 2
        color = "horn_tip*" if i == 4 else "scale"
        parts.append(part(f"tail{i}", at, [(-half, -half, 0, half, half, 2.3, color)], before, (-22 if i == 0 else 0, 0, 0)))
        before, at, size = f"tail{i}", [0, 0, 2.1], size * .8
    return parts


def jelly():
    """A jellyfish that swims above your head."""
    parts = [part("bell", [0, 0, 0], [(-2.6, -4.4, -2.6, 2.6, -3.4, 2.6, "jelly*"), (-3.8, -3.4, -3.8, 3.8, -1.4, 3.8, "jelly*"),
                                      (-1.2, -3.0, -1.2, 1.2, -.9, 1.2, "jelly_heart*")]),
             part("rim", [0, -1.4, 0], [(-4.5, 0, -4.5, 4.5, 1.1, -3.8, "jelly_rim*"), (-4.5, 0, 3.8, 4.5, 1.1, 4.5, "jelly_rim*"),
                                       (-4.5, 0, -3.8, -3.8, 1.1, 3.8, "jelly_rim*"), (3.8, 0, -3.8, 4.5, 1.1, 3.8, "jelly_rim*")], "bell")]
    places = [(-3.6, -3.6), (0, -4.0), (3.6, -3.6), (4.0, 0), (3.6, 3.6), (0, 4.0), (-3.6, 3.6), (-4.0, 0), (-1.3, 1), (1.3, -1)]
    for n, (x, z) in enumerate(places):
        before, at = "rim", [x, .8, z]
        for i in range(4):
            half = .36 - i * .06
            color = "jelly_heart*" if n > 7 else "jelly_arm*"
            parts.append(part(f"arm{n}_{i}", at, [(-half, 0, -half, half, 1.9, half, color)], before))
            before, at = f"arm{n}_{i}", [0, 1.8, 0]
    return parts


def shards():
    """A crown of loose pieces of glass that turn around your head."""
    parts = []
    for i in range(10):
        angle = i * math.pi / 5
        big, high = (1.05, 4.6) if i % 2 == 0 else (.7, 2.7)
        color = "glass*" if i % 2 == 0 else "glass_pink*"
        parts.append(part(f"shard{i}", [round(5.6 * math.sin(angle), 3), -8.6, round(5.6 * math.cos(angle), 3)], [
            (-big, -high, -big * .55, big, 0, big * .55, color), (-big * .62, -high - 1.3, -big * .35, big * .62, -high, big * .35, "glass_rim*"),
            (-big * .55, 0, -big * .33, big * .55, 1.1, big * .33, "glass_blue*"),
            (-big * .3, -high * .8, -big * .2, big * .3, -.4, big * .2, "glass_heart*" if i % 2 == 0 else "glass_rim*")],
            turn=(0, math.degrees(angle), 0)))
    return parts


def koi():
    """Two fish of glass that swim after each other above your head, a white and a pink one."""
    parts = []
    for name, body, spot in (("a", "glass*", "glass_pink*"), ("b", "glass_pink*", "glass_rim*")):
        parts.append(part(f"{name}0", [0, 0, 0], [
            (-1.25, -1.15, -2.2, 1.25, 1.15, 1, body), (-.85, -.7, -3.1, .85, .85, -2.2, body), (-.5, -.45, -1.6, .5, .5, .8, "glass_heart*"),
            (-1.4, -.6, -1.9, -1.2, 0, -1.3, "velvet"), (1.2, -.6, -1.9, 1.4, 0, -1.3, "velvet"),
            (-.9, -1.3, -1.7, .7, -1.1, .3, spot), (-.95, .5, -3.7, -.8, .65, -2.8, "glass_rim*"), (.8, .5, -3.7, .95, .65, -2.8, "glass_rim*")]))
        for side, s in (("l", 1), ("r", -1)):
            lo, hi = sorted((0, s * 2.7))
            parts.append(part(f"{name}{side}", [s * 1.2, .5, -.9], [(lo, -.08, 0, hi, .08, 1.5, "glass_rim*"), (lo * .8, -.07, 1.5, hi * .8, .07, 2.6, spot)], f"{name}0"))
        before, at = f"{name}0", [0, 0, .9]
        for i, (half, long) in enumerate(((1.15, 1.9), (.95, 1.8), (.7, 1.6), (.42, 1.3)), 1):
            boxes = [(-half, -half, 0, half, half, long + .1, body)]
            if i < 4:
                boxes.append((-half * .4, -half * .4, 0, half * .4, half * .4, long, "glass_heart*"))
                boxes.append((-.1, -half - 1.5 + i * .35, .1, .1, -half, long + .1, "glass_rim*"))
            if i % 2:
                boxes.append((-half * .8, -half - .12, .2, half * .5, -half + .1, long, spot))
            parts.append(part(f"{name}{i}", at, boxes, before))
            before, at = f"{name}{i}", [0, 0, long]
        for i, long in ((5, 2.2), (6, 2.4)):
            parts.append(part(f"{name}{i}", at, [(-.1, -1.9 - (i - 5) * .7, .5 * (6 - i), .1, -.1, long, "glass_rim*" if i == 5 else spot),
                                                 (-.1, .1, .5 * (6 - i), .1, 1.9 + (i - 5) * .7, long, "glass_rim*" if i == 5 else spot)], before))
            before, at = f"{name}{i}", [0, 0, long]
    return parts


if __name__ == "__main__":
    palette()
    models = {make.__name__: make() for make in (laurel, crown, dragon, jelly, shards, koi)}
    colors = {name: i for i, name in enumerate(NAMES)}
    (OUT / "wear").mkdir(exist_ok=True)
    (OUT / "wear/models.json").write_text(json.dumps({"colors": colors, "models": models}, separators=(",", ":")) + "\n")
