#!/usr/bin/env python3
"""Draws the wings and the cape of the dragon set: `python3 dragon.py`. Smooth, like `glass.py`, which it uses."""
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import glass
from glass import ASSETS, FINE, logo, mix, put, soft

NIGHT, PLUM, BLOOD, EMBER, GOLD = (np.array(c, float) for c in ((26, 18, 30), (74, 24, 44), (158, 30, 38), (255, 112, 36), (255, 206, 104)))


def line(points, steps=400):
    """A smooth line through three points."""
    t = np.linspace(0, 1, steps)[:, None]
    a, b, c = np.array(points, float)
    return (1 - t) ** 2 * a + 2 * t * (1 - t) * b + t ** 2 * c


def shape(points, size, blur=1.2):
    image = Image.new("L", (size, size))
    ImageDraw.Draw(image).polygon([tuple(p * FINE) for p in points], fill=255)
    return np.asarray(image.filter(ImageFilter.GaussianBlur(blur)), float) / 255


def strokes(lines, size, blur, wide):
    """Lines that get thinner towards their end."""
    image = Image.new("L", (size, size))
    draw = ImageDraw.Draw(image)
    for points in lines:
        for i, (x, y) in enumerate(points * FINE):
            r = wide * FINE / 2 * (1 - .72 * i / len(points))
            draw.ellipse((x - r, y - r, x + r, y + r), fill=255)
    return np.asarray(image.filter(ImageFilter.GaussianBlur(blur)), float) / 255


def wings():
    """Skin between long fingers with fire in it, and the bones in front."""
    size = 64 * FINE
    y, x = (np.mgrid[0:size, 0:size] + .5) / FINE
    wrist = np.array((25, 8.))
    tips = [(63, 9), (61, 32), (49, 50), (30, 58), (11, 49)]
    bends = [(46, 1), (46, 13), (39, 26), (29, 32), (17, 26)]
    fingers = [line((wrist, b, t)) for b, t in zip(bends, tips)]
    edge = []
    for a, b in zip(tips, tips[1:]):
        a, b = np.array(a, float), np.array(b, float)
        edge.append(line((a, (a + b) / 2 + (wrist - (a + b) / 2) * .42, b), 60))
    outline = np.vstack([line(((1, 29), (9, 13), wrist), 80), fingers[0]] + edge + [line((tips[-1], (4, 40), (1, 33)), 60)])
    skin = shape(outline, size)
    depth = np.asarray(Image.fromarray((skin * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(13)), float) / 255
    hem = np.clip(1 - soft((depth - .5) / .42), 0, 1)
    out = np.hypot(x - wrist[0], y - wrist[1]) / 50
    color = mix(mix(np.full((size, size, 3), NIGHT), PLUM, out * 2.2), BLOOD, soft((out - .25) / .65))
    color = mix(color, EMBER, hem * .55 * soft(out * 1.6))
    # Veins of fire that leave the fingers
    veins = []
    for i, (a, b) in enumerate(zip(fingers, fingers[1:])):
        main = line((wrist, (a[200] + b[200]) / 2, (a[399] + b[399]) / 2 * .72 + wrist * .28))
        veins.append(main)
        for part, long in ((.4, .3), (.62, .42), (.82, .5)):
            for finger in (a, b):
                start, stop = main[int(part * 399)], finger[int(min(.97, part * .85 + .16) * 399)]
                veins.append(line((start, start * .6 + stop * .4 + (start - wrist) * .06, start + (stop - start) * (long + .25)), 160))
    vein = strokes(veins, size, 1.6, .8) * skin
    halo = strokes(veins, size, 9, 1.6) * skin
    color = mix(mix(color, EMBER, halo * .9), GOLD, vein * .9)
    colors, alphas = [color], [skin * .96]
    glow, light = [mix(np.full((size, size, 3), EMBER), GOLD, vein)], [skin * np.clip(vein * .95 + halo * .8 + hem * .3 * soft(out * 1.6), 0, 1)]
    # Fingers, and then the arm
    for lines, wide in ((fingers, 2.1), ([line(((1, 30), (8, 14), wrist)), line((wrist, (24, 3), (29, -1)))], 4.2)):
        bone = strokes(lines, size, 1.3, wide)
        ridge = strokes([p + (-.12 * wide, -.16 * wide) for p in lines], size, 3, wide * .4)
        c = mix(np.full((size, size, 3), NIGHT), np.array((132, 84, 104.)), ridge * 1.5)
        colors.append(c)
        alphas.append(bone)
        glow.append(np.full((size, size, 3), EMBER))
        light.append(bone * .12)
    glass.save("dragon_wings", np.concatenate(colors, 1), np.concatenate(alphas, 1))
    glass.save("dragon_wings_glow", np.concatenate(glow, 1), np.concatenate(light, 1))


def cape():
    """Scales that lie over each other, with fire under them."""
    wide, high = 240, 384
    y, x = np.mgrid[0:high, 0:wide] + .5
    color, light = np.full((high, wide, 3), EMBER * .8), np.full((high, wide), .8)
    step, tall = 30, 21
    # From the bottom row up, because every scale lies on the ones below
    for row in range(high // tall + 2, -2, -1):
        for column in range(-1, wide // step + 2):
            cx, cy = (column + .5 * (row % 2)) * step, row * tall
            a, b = np.abs(x - cx) / (step * .5), (y - cy) / (tall * 1.75)
            # A round shield with a point
            inside = 1 - np.clip(np.maximum(a ** 2.2 + np.clip(b, 0, 2) ** 1.9, -b * 6), 0, 2)
            cover = soft(inside / .09)
            middle = np.exp(-(a / .16) ** 2)
            tone = mix(mix(np.full((high, wide, 3), NIGHT), PLUM, np.clip(1.15 - b * 1.3, 0, 1)), BLOOD, soft((b - .35) / .7) * .75)
            tone = mix(tone, np.array((190, 96, 92.)), middle * .28 * np.clip(b, 0, 1))
            color, light = mix(color, tone, cover), light * (1 - cover)
    r = 26
    away = np.hypot(np.maximum(np.abs(x - wide / 2) - wide / 2 + r, 0), np.maximum(np.abs(y - high / 2) - high / 2 + r, 0)) - r
    mask = np.clip(-away / 2, 0, 1)
    rim = np.exp(-((np.minimum(away, 0) + 5) / 3.5) ** 2)
    mark = put(np.zeros((high, wide)), logo(118, 1), wide / 2, 165)
    around = put(np.zeros((high, wide)), logo(118, 7), wide / 2, 165)
    color = mix(mix(mix(color, NIGHT * .5, around * 1.3), EMBER, rim * .9), GOLD, mark)
    color = mix(color, np.array((255, 240, 200.)), mark * np.clip((170 - y) / 90, 0, 1) * .7)
    light = light * (1 - np.clip(around * 1.5, 0, 1))
    glass.save("dragon_cape", color, mask)
    glass.save("dragon_cape_glow", mix(np.full((high, wide, 3), EMBER), GOLD, mark), mask * np.clip(light + rim * .7 + mark * .8, 0, 1))


if __name__ == "__main__":
    wings()
    cape()
