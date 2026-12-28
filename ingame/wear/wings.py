#!/usr/bin/env python3
"""Draws the wings of Arete: `python3 wings.py`. Needs numpy and Pillow.

One wing is three thin sheets of 64 x 64 pixels that lie on top of each other, from back to front, next to each other
in one picture. The wing grows from the left edge. `_glow` has the pixels that give light.
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

SIZE, SHEETS = 64, 3
OUT = Path(__file__).parent.parent / "src/main/resources/assets/arete/textures/wear/wings"
Y, X = np.mgrid[0:SIZE, 0:SIZE] + 0.5


def rgb(text):
    return [np.array([int(c[i:i + 2], 16) for i in (0, 2, 4)], np.uint8) for c in text.split()]


class Wing:
    def __init__(self):
        self.color = np.zeros((SHEETS, SIZE, SIZE, 4), np.uint8)
        self.glow = np.zeros((SHEETS, SIZE, SIZE, 4), np.uint8)
        self.noise = np.random.default_rng(7).random((SIZE, SIZE))

    def paint(self, sheet, mask, color, glow=0, alpha=255):
        self.color[sheet][mask] = [*color, alpha]
        self.glow[sheet][mask] = [*color, int(255 * glow)] if glow else 0

    def save(self, name):
        OUT.mkdir(parents=True, exist_ok=True)
        for data, end in ((self.color, ""), (self.glow, "_glow")):
            if data.any():
                Image.fromarray(np.concatenate(list(data), 1)).save(OUT / f"{name}{end}.png")


def curve(points, steps=160):
    """A smooth line through the points: where it is, and how far along."""
    points = np.array(points, float)
    if len(points) == 3:
        t = np.linspace(0, 1, steps)[:, None]
        a, b, c = points
        return (1 - t) ** 2 * a + 2 * t * (1 - t) * b + t ** 2 * c
    p = np.vstack([2 * points[0] - points[1], points, 2 * points[-1] - points[-2]])
    out = []
    for i in range(1, len(p) - 2):
        t = np.linspace(0, 1, steps // (len(points) - 1), endpoint=False)[:, None]
        out.append(.5 * (2 * p[i] + (p[i + 1] - p[i - 1]) * t + (2 * p[i - 1] - 5 * p[i] + 4 * p[i + 1] - p[i + 2]) * t ** 2
                         + (3 * p[i] - p[i - 1] - 3 * p[i + 1] + p[i + 2]) * t ** 3))
    return np.vstack(out + [points[-1:]])


def along(line):
    """For every pixel: how far along the line it is (0 to 1), and how far beside it (left is negative)."""
    d = np.hypot(X[..., None] - line[:, 0], Y[..., None] - line[:, 1])
    near = d.argmin(-1)
    way = np.gradient(line, axis=0)[near]
    side = np.sign(way[..., 0] * (Y - line[near, 1]) - way[..., 1] * (X - line[near, 0]))
    return near / (len(line) - 1), d.min(-1) * side


def feather(wing, sheet, root, tip, width, ramp, bend=0.12, glow=0, tipped=0.8):
    """ramp: outline, dark, middle, light, shaft, tip dark, tip light."""
    root, tip = np.array(root, float), np.array(tip, float)
    way = tip - root
    middle = (root + tip) / 2 + np.array([way[1], -way[0]]) * bend
    t, side = along(curve([root, middle, tip]))
    half = width / 2 * np.minimum(1, (0.55 + t * 0.9)) * np.sqrt(np.clip(1 - np.clip((t - .72) / .28, 0, 1) ** 2, 0, 1))
    inside = (np.abs(side) <= half) & (t < 0.995)
    tone = np.where(side < -half * .35, 3, np.where(side > half * .45, 1, 2))
    tone = np.where((wing.noise > .95) & (tone > 1), tone - 1, tone)
    gold = t > tipped + 0.05 * np.cos(side * 2)
    for i in (1, 2, 3):
        wing.paint(sheet, inside & (tone == i), ramp[i])
    wing.paint(sheet, inside & gold, ramp[5])
    wing.paint(sheet, inside & gold & (side < 0), ramp[6], glow)
    wing.paint(sheet, inside & (np.abs(side) < .55) & (t < tipped), ramp[4])
    wing.paint(sheet, inside & (side > half - 1) & (half > 1.2), ramp[0])


def bone(wing, sheet, points, thick, ramp, glow=0):
    t, side = along(curve(points))
    half = thick / 2 * (1 - t * .45)
    inside = np.abs(side) <= half
    wing.paint(sheet, inside, ramp[1])
    wing.paint(sheet, inside & (side < half * .3), ramp[2])
    wing.paint(sheet, inside & (side < -half * .3), ramp[3], glow)


def fan(roots, tips, count):
    a, b = curve(roots), curve(tips)
    pick = np.linspace(0, len(a) - 1, count).astype(int), np.linspace(0, len(b) - 1, count).astype(int)
    return list(zip(a[pick[0]], b[pick[1]]))


def halo():
    """White feathers with gold ends."""
    wing = Wing()
    ramp = rgb("8f8073 cbbdab e9dfcf fffaf0 ffffff cf8a1e ffd366")
    arm = [(1, 30), (12, 13), (27, 6), (40, 8)]
    for root, tip in fan([(6, 26), (14, 14), (28, 9), (40, 9)], [(8, 48), (21, 62), (43, 59), (58, 41), (63, 13)], 10):
        feather(wing, 0, root, tip, 8.4, ramp, glow=.8)
    for root, tip in fan([(4, 27), (13, 14), (27, 8), (38, 8)], [(7, 39), (19, 45), (35, 40), (47, 27), (51, 14)], 9):
        feather(wing, 1, root, tip, 7.6, ramp, tipped=2)
    for root, tip in fan([(3, 27), (12, 13), (26, 7), (37, 7)], [(6, 34), (16, 31), (29, 25), (39, 18), (43, 11)], 9):
        feather(wing, 2, root, tip, 6, ramp, tipped=2)
    bone(wing, 2, arm, 5.5, ramp)
    wing.save("halo")


def ember():
    """A dragon's wing with glowing veins."""
    wing = Wing()
    skin = rgb("3a0f12 5a1518 7c1d1a a02a1c")
    ramp = rgb("120d12 1c141b 2c2029 4a3743 4a3743")
    hot = rgb("ff7a1f ffc04d")
    wrist = (24, 7)
    tips = [(62, 14), (59, 36), (45, 51), (26, 56), (8, 47)]
    fingers = [curve([wrist, ((wrist[0] + x) / 2 + (y - 7) * .13, (wrist[1] + y) / 2 - (x - 24) * .16), (x, y)]) for x, y in tips]
    fingers.append(curve([(1, 30), (3, 36), (5, 42)]))
    for a, b in zip(fingers, fingers[1:]):
        u = np.linspace(0, 1, 90)
        end = [(a[-1] + b[-1]) / 2 * .8 + np.array(wrist) * .2]
        edge = curve([a[-1], end[0], b[-1]], 90)
        # Skin between two fingers, with a hollow edge
        for i, s in enumerate(np.linspace(0, 1, 110)):
            top = a * (1 - s) + b * s
            stop = edge[int(s * 89)]
            reach = min(1, np.hypot(*(stop - top[0])) / max(1, np.hypot(*(top[-1] - top[0]))))
            pts = top[:int(len(top) * reach)]
            ix = np.clip(pts.astype(int), 0, SIZE - 1)
            part = np.arange(len(pts)) / len(top)
            shade = np.clip((part * 3.2 + abs(s - .5) * 1.1 - .2 + (wing.noise[ix[:, 1], ix[:, 0]] - .5) * .6).astype(int), 0, 3)
            wing.color[0][ix[:, 1], ix[:, 0], :3] = np.array(skin)[shade]
            wing.color[0][ix[:, 1], ix[:, 0], 3] = 255
        middle = curve([a[20], (a[80] + b[80]) / 2, (a[118] + b[112]) / 2])
        t, side = along(middle)
        vein = (np.abs(side) < .6) & (t > .12) & (t < .97) & (wing.color[0][..., 3] > 0)
        wing.paint(0, vein, hot[0], .9)
        wing.paint(0, vein & (t < .5), hot[1], 1)
    for line in fingers[:-1]:
        t, side = along(line)
        half = 1.7 - t * 1.0
        wing.paint(1, np.abs(side) <= half, ramp[2])
        wing.paint(1, (np.abs(side) <= half) & (side < -.2), ramp[3])
    bone(wing, 2, [(1, 30), (8, 17), (24, 7)], 6, ramp)
    bone(wing, 2, [(24, 8), (25, 3), (29, 0)], 4, rgb("6b5a52 8d7a6c b9a48f e6d3b8"))
    wing.save("ember")


def blossom():
    """A butterfly of cherry blossom."""
    wing = Wing()
    pink = rgb("8c2f5b c2487f e573a2 f79cc0 ffc4da ffe6ef")
    gold = rgb("ffd366")[0]

    def lobe(sheet, center, tip, width, rings):
        t, side = along(curve([center, ((center[0] + tip[0]) / 2, (center[1] + tip[1]) / 2 - 3), tip]))
        half = width / 2 * np.sin(np.clip(t * .86 + .1, 0, 1) * np.pi) ** .62
        half *= 1 + .05 * np.cos(t * 26)
        inside = (np.abs(side) <= half) & (t > 0) & (t < .998)
        rim = 1 - np.minimum(np.clip((half - np.abs(side)) / (width * .32), 0, 1), np.clip((1 - t) * 3.4, 0, 1))
        tone = np.clip((4.3 - rim * 4.6 + (wing.noise - .5) * .35), 0, 4).astype(int)
        for i, c in enumerate(pink):
            wing.paint(sheet, inside & (tone == i), c)
        lines = np.abs(((side / np.maximum(half, 1)) * 3.5) % 1 - .5) > .44
        wing.paint(sheet, inside & lines & (tone > 1) & (t < .85) & (t > .1), pink[2])
        for at, off, size in rings:
            line = curve([center, ((center[0] + tip[0]) / 2, (center[1] + tip[1]) / 2 - 3), tip])
            c = line[int(at * 159)]
            way = np.gradient(line, axis=0)[int(at * 159)]
            c = c + np.array([-way[1], way[0]]) / np.hypot(*way) * off
            r = np.hypot(X - c[0], Y - c[1])
            petals = size * (.55 + .45 * np.abs(np.cos(2.5 * np.arctan2(Y - c[1], X - c[0]))))
            wing.paint(sheet, inside & (r < petals + 1), pink[1])
            wing.paint(sheet, inside & (r < petals), pink[5], .55)
            wing.paint(sheet, inside & (r < size * .32), gold, 1)

    lobe(0, (1, 31), (43, 60), 27, [(.6, 0, 7), (.86, 3, 3.4), (.34, -4, 3)])
    lobe(1, (1, 29), (61, 7), 35, [(.68, 0, 9), (.42, -7, 4), (.88, 8, 3.6), (.42, 7, 3.4), (.9, -8, 3)])
    bone(wing, 2, [(0, 30), (12, 21), (26, 12)], 2.6, [pink[0]] * 4)
    wing.save("blossom")


def frost():
    """Loose splinters of ice that give light."""
    wing = Wing()
    ice = rgb("2f63b8 4f93e0 86c6f7 c6ecff ffffff")

    def splinter(sheet, root, tip, width, glow):
        root, tip = np.array(root, float), np.array(tip, float)
        t, side = along(np.linspace(root, tip, 160))
        half = width / 2 * np.where(t < .3, t / .3, (1 - t) / .7) ** .9
        inside = (np.abs(side) <= half + .25) & (t > 0) & (t < .999)
        wing.paint(sheet, inside & (side >= 0), ice[1], glow * .5)
        wing.paint(sheet, inside & (side < 0), ice[3], glow * .8)
        wing.paint(sheet, inside & (side >= 0) & (t > .55), ice[0], glow * .5)
        wing.paint(sheet, inside & (side < 0) & (t > .6), ice[2], glow * .7)
        wing.paint(sheet, inside & (np.abs(side) < .55), ice[4], glow)

    for root, tip in fan([(9, 30), (17, 20), (29, 14), (40, 12)], [(12, 55), (30, 61), (48, 52), (58, 34), (63, 9)], 8):
        splinter(0, root, tip, 8, .8)
    for root, tip in fan([(5, 27), (13, 17), (25, 10), (35, 8)], [(6, 42), (19, 45), (34, 39), (45, 25), (50, 5)], 7):
        splinter(1, root, tip, 7, .9)
    for root, tip in (((1, 31), (15, 14)), ((9, 19), (30, 6)), ((24, 9), (42, 3))):
        splinter(2, root, tip, 6, 1)
    wing.save("frost")


def inside(points):
    """All pixels in a shape with straight edges."""
    image = Image.new("L", (SIZE * 4, SIZE * 4))
    ImageDraw.Draw(image).polygon([(x * 4, y * 4) for x, y in points], fill=255)
    return np.asarray(image.resize((SIZE, SIZE), Image.BOX)) > 127


def shrink(mask):
    grown = np.pad(mask, 1)
    return mask & grown[:-2, 1:-1] & grown[2:, 1:-1] & grown[1:-1, :-2] & grown[1:-1, 2:]


def glass():
    """Clear panes like a church window, pink at the back and as blue as ice at the ends."""
    wing = Wing()
    rng = np.random.default_rng(12)
    pink, milk, ice, white = (np.array(c, float) for c in ((255, 142, 190), (244, 240, 252), (176, 214, 255), (255, 255, 255)))
    upper = [(0, 29), (5, 17), (15, 7), (30, 1), (47, 0), (63, 3), (56, 11), (61, 21), (51, 25), (52, 36), (39, 34), (34, 41), (20, 37), (8, 35)]
    lower = [(0, 29), (10, 33), (22, 35), (36, 40), (46, 47), (40, 50), (42, 59), (31, 56), (27, 63), (17, 56), (12, 59), (6, 45)]
    for sheet, shape, count in ((0, lower, 9), (1, upper, 15)):
        mask = inside(shape)
        # Panes that get longer away from the back
        spots = np.argwhere(mask)[rng.permutation(mask.sum())]
        seeds = []
        for y, x in spots:
            if all(np.hypot(x - a, y - b) > 6 + x * .13 for a, b in seeds) and len(seeds) < count:
                seeds.append((x, y))
        seeds = np.array(seeds, float)
        far = np.hypot(X[..., None] - .5 - seeds[:, 0], Y[..., None] - .5 - seeds[:, 1])
        pane = far.argmin(-1)
        near = np.sort(far, -1)
        lead = mask & (near[..., 1] - near[..., 0] < 1.15)
        rim = mask & ~shrink(mask)
        for n in range(len(seeds)):
            here = mask & (pane == n)
            for light in (False, True):
                # Every pane is cut in a light and a dark half
                turn = n * 2.4
                half = here & (((X - seeds[n, 0]) * np.cos(turn) + (Y - seeds[n, 1]) * np.sin(turn) > 0) == light)
                if not half.any():
                    continue
                out = np.hypot(X[half].mean(), Y[half].mean() - 29) / 62
                color = pink * max(0, 1 - out * 2.1) + milk * (1 - abs(out * 2.1 - 1)) + ice * max(0, out * 2.1 - 1) if out < .95 else ice
                if light:
                    color = color * .6 + white * .4
                wing.paint(sheet, half, color.clip(0, 255), .16, 150 if light else 132)
        wing.paint(sheet, lead, (255, 250, 255), .55, 225)
        wing.paint(sheet, rim, (255, 255, 255), .8, 245)
    bone(wing, 2, [(0, 30), (6, 17), (16, 7), (31, 1)], 3, rgb("ffb3d1 ffc9de ffe3ee ffffff"), .7)
    # A pink stone where the panes come together
    stone = np.abs(X - 5) + np.abs(Y - 27) < 5
    wing.paint(2, stone, (255, 255, 255), .8)
    wing.paint(2, np.abs(X - 5) + np.abs(Y - 27) < 3.6, (255, 111, 168), 1)
    wing.save("glass")


if __name__ == "__main__":
    for draw in (halo, ember, blossom, frost, glass):
        draw()
