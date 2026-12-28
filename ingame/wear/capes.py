#!/usr/bin/env python3
"""Draws the moving patterns of the capes and bandanas: `python3 capes.py`. Needs numpy and Pillow.

One picture holds 32 frames of 40 x 64 pixels, 8 next to each other, that go around without a jump. A bandana uses the
same picture. `_glow` has the pixels that give light.
"""
from pathlib import Path
import numpy as np
from PIL import Image

W, H, FRAMES, ACROSS = 40, 64, 32, 8
ASSETS = Path(__file__).parent.parent / "src/main/resources/assets/arete"
OUT = ASSETS / "textures/wear/capes"
Y, X = np.mgrid[0:H, 0:W] + 0.5
TURN = 2 * np.pi


def ramp(text, value, dither=0.0):
    """Picks a color for every value from 0 to 1. dither mixes neighbours in a checked pattern."""
    colors = np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in text.split()], float)
    checks = ((X.astype(int) + Y.astype(int)) % 2 - .5) * dither
    return colors[np.clip((value * len(colors) + checks).astype(int), 0, len(colors) - 1)]


def smoke(seed, scale, waves=9, speed=1):
    """Soft clouds that come back to the start after all frames. Gives a function of the time (0 to 1)."""
    rng = np.random.default_rng(seed)
    parts = [(rng.normal(0, 1 / scale), rng.normal(0, 1 / scale), rng.integers(-speed, speed + 1), rng.random() * TURN)
             for _ in range(waves)]

    def at(t, dx=0, dy=0):
        total = sum(np.sin((X + dx) * a + (Y + dy) * b + TURN * (c * t) + d) for a, b, c, d in parts)
        return .5 + total / (2.6 * np.sqrt(waves))
    return at


def stars(seed, count, top=H):
    rng = np.random.default_rng(seed)
    return [(rng.integers(0, W), rng.integers(0, top), rng.random(), rng.integers(1, 3)) for _ in range(count)]


def twinkle(image, light, points, t, color=(255, 255, 255)):
    for x, y, phase, speed in points:
        bright = max(0, np.sin(TURN * (t * speed + phase))) ** 2
        image[y, x] = image[y, x] * (1 - bright) + np.array(color) * bright
        light[y, x] = max(light[y, x], bright * .8)


def mark(size, x, y):
    """The logo of Arete as a mask."""
    logo = Image.open(ASSETS / "icon/logo.png").convert("RGBA").getchannel("A")
    logo = logo.crop(logo.getbbox())
    high = round(size * logo.height / logo.width)
    small = np.asarray(logo.resize((size, high), Image.BOX)) > 118
    mask = np.zeros((H, W), bool)
    mask[y:y + high, x:x + size] = small
    return mask


def outlined(mask):
    grown = mask.copy()
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        grown |= np.roll(mask, (dy, dx), (0, 1))
    return grown & ~mask


def shine(t, mask):
    """Gold with a streak of light that runs over it."""
    way = (X + Y * .6) / 78
    streak = np.abs((way - t * 1.6 + .3) % 1.6 - .3) < .07
    gold = ramp("c98a1c e8ad37 ffd366 ffe7a3", 1 - (Y - Y[mask].min()) / max(1, np.ptp(Y[mask])) * .9, .5)
    gold[streak] = (255, 252, 235)
    return gold


def aurora():
    sky, peaks = stars(3, 34, 44), smoke(11, 4, 7, 0)(0)
    veil, folds = smoke(5, 13, 6, 1), smoke(8, 4, 6, 1)
    logo = mark(18, 11, 20)
    for i in range(FRAMES):
        t = i / FRAMES
        image, light = ramp("070a1e 0a1130 0f1a45 162659", Y / H, .8), np.zeros((H, W))
        twinkle(image, light, sky, t)
        for base, colors, seed in ((26, "0f5c5a 1fae86 5df2b0 c8ffe0", 0), (15, "3a1f7a 7a3fd0 c07bff f0d2ff", 9)):
            low = base + 9 * (veil(t, seed * 5, 0)[0] - .5) * 2.6 + 3 * np.sin(X / 6 + TURN * t + seed)
            high = low - 15 - 9 * folds(t, seed, 0)[5]
            part = np.clip((low - Y) / (low - high), -1, 2)
            strength = np.where((part > 0) & (part < 1), np.clip(1 - part, 0, 1) ** .8 * (.55 + .6 * folds(t, seed, 0)[9]), 0)
            on = strength > .16
            image[on] = ramp(colors, np.clip(strength * 1.05, 0, .99), .9)[on]
            light = np.where(on, np.maximum(light, strength * .6), light)
        for ground, color in ((46, (13, 26, 56)), (52, (7, 14, 33))):
            ridge = ground - 9 * np.abs(((X[0] + ground * 3) / 13) % 1 - .5) * 2 + 4 * (peaks[ground - 40] - .5)
            image[Y > ridge] = color
            light[Y > ridge] = 0
        yield image, light, logo, t


def tide():
    logo = mark(18, 11, 8)
    foam = smoke(4, 2.2, 8, 1)
    for i in range(FRAMES):
        t = i / FRAMES
        image, light = ramp("3b1c5a 7a2c6b c9485f f47f4f ffb75a ffe08a", Y / 34, .9), np.zeros((H, W))
        # The logo is the sun, with light around it
        away = np.hypot(X - 20, Y - 18)
        image[away < 14.5 + .7 * np.sin(TURN * t)] = (255, 205, 110)
        image[away < 12.5] = (247, 120, 72)
        for n, (level, high, long, speed, colors) in enumerate((
                (31, 2.0, 20, 1, "c2566b 8a3a72"), (37, 3.0, 40, 1, "2f6fa8 235488 1c4474"),
                (43, 4.2, 40, -1, "2f93b8 1f6f9e 185586 12406c"), (52, 5.0, 40, 1, "49c2cf 2795b5 17699a 0f4a78 0b355c"))):
            phase = TURN * (X / long - speed * t) + n * 1.7
            crest = level - high * (np.sin(phase) + .35 * np.sin(2 * phase + .8))
            deep = Y - crest
            water = deep > 0
            image[water] = ramp(colors, np.clip(deep / 17, 0, .99), .9)[water]
            light[water] = 0
            if n:
                cap = water & (deep < 1.1 + 2.6 * foam(t, n * 9, 0) * (np.sin(phase) > .1))
                image[cap] = (240, 252, 255)
                light[cap] = .25
        yield image, light, logo, t


def nebula():
    sky = stars(9, 46)
    clouds, more, dust = smoke(21, 9, 9, 1), smoke(22, 5, 9, 1), smoke(23, 11, 7, 1)
    logo = mark(24, 8, 19)
    for i in range(FRAMES):
        t = i / FRAMES
        bend = 9 * (dust(t) - .5)
        thick = np.clip(clouds(t, bend, -bend) * .75 + more(t, -bend, bend) * .4 - .12, 0, .99)
        image = ramp("0a0618 160a2e 2a0f4d 4a1677 7a2299 b73aa8 f0689f ffb089", thick ** 1.35, .9)
        blue = dust(t) > .66
        image[blue] = ramp("0a0c26 121a4a 1d3180 2f5cc0 5ca0f0", thick, .9)[blue]
        light = np.clip(thick - .5, 0, 1) * 1.1
        twinkle(image, light, sky, t)
        yield image, light, logo, t


def gilded():
    flow = smoke(31, 8, 7, 1)
    logo = mark(24, 8, 18)
    for i in range(FRAMES):
        t = i / FRAMES
        lines = np.abs((flow(t) * 5) % 1 - .5) * 2
        image, light = ramp("0d0d12 14141b 1c1b24", Y / H, .7), np.zeros((H, W))
        near = np.clip(np.hypot((X - 20) * 1.15, (Y - 32) * .8) / 20 - .55, 0, 1)
        for edge, color, glow in ((.17, (92, 62, 20), 0), (.08, (232, 173, 55), .6)):
            on = (lines < edge) & (near > .12)
            image[on], light[on] = color, glow
        border = (X < 2) | (X > W - 2) | (Y < 2) | (Y > H - 2)
        around = (np.arctan2(Y - 32, X - 20) / TURN - t) % .5
        image[border] = ramp("fff2c4 ffd366 e8ad37 a8741d 8a5c14", np.clip(around * 2, 0, .99), .5)[border]
        light[border & (around < .12)] = .8
        yield image, light, logo, t


def glass():
    """Panes of clear glass in which the light goes from one to the next."""
    rng = np.random.default_rng(5)
    seeds = []
    while len(seeds) < 17:
        spot = rng.random(2) * (W, H)
        if all(np.hypot(*(spot - other)) > 9 for other in seeds):
            seeds.append(spot)
    seeds = np.array(seeds)
    far = np.hypot(X[..., None] - seeds[:, 0], Y[..., None] - seeds[:, 1])
    pane, near = far.argmin(-1), np.sort(far, -1)
    lead = near[..., 1] - near[..., 0] < 1.3
    border = (X < 1) | (X > W - 1) | (Y < 1) | (Y > H - 1)
    turn = pane * 2.4
    cut = (X - seeds[pane, 0]) * np.cos(turn) + (Y - seeds[pane, 1]) * np.sin(turn) > 0
    warm = np.exp(-((X - 20) / 17) ** 2 - ((Y - 28) / 22) ** 2)[..., None]
    cool = (Y / H)[..., None]
    logo = mark(24, 8, 17)
    for i in range(FRAMES):
        t = i / FRAMES
        image = np.array((242, 239, 251.)) * (1 - cool * .75) + np.array((178, 214, 255.)) * cool * .75
        image = image * (1 - warm * .85) + np.array((255, 156, 198.)) * warm * .85
        # Each pane lights up in its turn, and a streak runs over all of them
        shine_ = (.5 + .5 * np.sin(TURN * (t + pane * .37))) ** 3 * .55 + cut * .22
        streak = np.clip(1 - np.abs(((X + Y * .7) / 85 - t) % 1 - .5) / .06, 0, 1)
        bright = np.clip(shine_ + streak * .8, 0, 1)[..., None]
        image = image * (1 - bright) + 255 * bright
        light, alpha = .1 + .25 * streak + .12 * shine_, .52 + .12 * cut + .14 * shine_ + .25 * streak
        for on, glow in ((lead, .3), (border, .5)):
            image[on], light[on], alpha[on] = 255, glow, .92
        edge = outlined(outlined(logo) | logo) | outlined(logo)
        image[edge], light[edge], alpha[edge] = (236, 120, 172), .15, .9
        yield image, light, logo, t, alpha


def save(name, frames):
    sheet = np.zeros((H * FRAMES // ACROSS, W * ACROSS, 4), np.uint8)
    glow = sheet.copy()
    for i, (image, light, logo, t, *clear) in enumerate(frames):
        edge = outlined(logo)
        image[edge] = image[edge] * (.8 if clear else .3)
        image[logo] = shine(t, logo)[logo]
        light[edge], light[logo] = 0, .55
        at = np.s_[i // ACROSS * H:(i // ACROSS + 1) * H, i % ACROSS * W:(i % ACROSS + 1) * W]
        solid = np.where(logo, 1, clear[0]) if clear else np.ones((H, W))
        sheet[at] = np.dstack([image, solid * 255]).clip(0, 255)
        glow[at] = np.dstack([image, np.where(light > .1, light * 255, 0)]).clip(0, 255)
    OUT.mkdir(parents=True, exist_ok=True)
    Image.fromarray(sheet).save(OUT / f"{name}.png")
    Image.fromarray(glow).save(OUT / f"{name}_glow.png")


if __name__ == "__main__":
    for draw in (aurora, tide, nebula, gilded, glass):
        save(draw.__name__, draw())
