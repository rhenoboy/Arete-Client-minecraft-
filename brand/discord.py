#!/usr/bin/env python3
"""Draws the Discord profile picture and the animated Discord banner.

The banner is a real Minecraft picture. The water moves, leaves fall, and the round world of the
logo hops over the letters, dives into the lake and jumps back home. The first frame has the whole logo, because Discord
shows only that one until you hover.

Needs: pip install pillow cairosvg fonttools numpy, and ffmpeg
Run from anywhere: python3 brand/discord.py
"""
import io
import math
import pathlib
import subprocess
import sys

import cairosvg
import numpy as np
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from PIL import Image, ImageDraw, ImageFilter

from make import APP, GOLD, INK, MARK, WORD_FONT, WORLD, mark, png

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / "discord"
SCENE = HERE / "discord/scene.jpg"
CREAM = "#F4F2EC"

W, H = 1360, 480  # drawn at twice the size of the banner
FRAMES, FPS = 74, 100 / 7  # a GIF counts in hundredths of a second, so 7 of them for each frame
TOP = 30  # where the banner starts in the picture

# The water in the picture, before it is mirrored
WATER = [
    (0, 475), (760, 482), (1560, 500), (1460, 535), (1410, 575), (1400, 600), (1200, 595), (1185, 720),
    (1065, 720), (1055, 598), (830, 605), (765, 720), (230, 720), (230, 630), (185, 590), (0, 530),
]

# The logo on the banner
MARK_AT, MARK_SCALE = (640, 112), 2.18
WORD_X, WORD_SCALE = 866, 3.1


def picture_and_water():
    image = Image.open(SCENE).convert("RGB")
    scale = W / image.width
    box = (0, TOP, image.width, TOP + H / scale)
    photo = image.resize((W, H), Image.LANCZOS, box=box).transpose(Image.FLIP_LEFT_RIGHT)

    # Soft and darker behind the logo, so the letters are easy to read
    x = np.linspace(0, 1, W)[None, :]
    y = np.linspace(0, 1, H)[:, None]
    away = np.sqrt(((x - 0.74) / 0.50) ** 2 + ((y - 0.47) / 0.95) ** 2)
    shade = 0.92 * (1 - np.clip(away, 0, 1) ** 2) ** 1.2
    shade = np.maximum(shade, 0.80 * np.clip((x - 0.45) / 0.4, 0, 1))[..., None]
    dusk = np.array([0.40, 0.27, 0.33])  # keeps the colors of the picture, only later in the evening
    soft = np.asarray(photo.filter(ImageFilter.GaussianBlur(5)))
    blur = np.clip(shade * 1.5, 0, 1)
    photo = np.asarray(photo) * (1 - blur) + soft * blur
    photo = (np.asarray(photo) * (1 - shade) + np.asarray(photo) * dusk * shade).round().astype(np.uint8)

    water = Image.new("L", (W, H))
    ImageDraw.Draw(water).polygon([(W - px * scale, (py - TOP) * scale) for px, py in WATER], fill=255)
    water = water.filter(ImageFilter.GaussianBlur(3))
    return photo, np.asarray(water).astype(np.float32)[..., None] / 255


def ripple(photo, water, t):
    """Every row of the water slides a little, more where it is close."""
    start = int(np.argmax(water.max(axis=(1, 2)) > 0))
    rows = np.arange(start, H)
    near = (rows - start) / (H - start)
    wave = np.sin(2 * np.pi * (14 * np.sqrt(near + 0.02) - 2 * t)) + 0.5 * np.sin(2 * np.pi * (31 * near + 3 * t))
    slide = (1.2 + 5 * near) * wave
    columns = np.arange(W)[None, :] + slide[:, None]
    left = np.floor(columns).astype(int)
    part = (columns - left)[..., None].astype(np.float32)
    row = rows[:, None]
    moved = photo[row, left.clip(0, W - 1)] * (1 - part) + photo[row, (left + 1).clip(0, W - 1)] * part
    out, mask = photo.copy(), water[start:]
    out[start:] = (photo[start:] * (1 - mask) + moved * mask).round().astype(np.uint8)
    return out


def make_leaves():
    random = np.random.default_rng(7)
    colors = [(226, 106, 28), (201, 62, 34), (240, 150, 44), (178, 44, 38)]
    leaves = []
    for i in range(13):
        near = random.random()
        leaves.append({
            "x": random.uniform(-0.08, 0.30) * W, "start": random.random(), "falls": 1 if near < 0.7 else 2,
            "size": 7 + 9 * near, "drift": random.uniform(60, 230), "sway": random.uniform(10, 34),
            "turns": int(random.integers(1, 4)), "phase": random.random(), "color": colors[i % 4],
        })
    return leaves


def draw_leaves(image, leaves, t):
    draw = ImageDraw.Draw(image)
    for leaf in leaves:
        way = (leaf["start"] + leaf["falls"] * t) % 1
        y = -30 + way * (H + 60)
        x = leaf["x"] + leaf["drift"] * way + leaf["sway"] * math.sin(2 * math.pi * (2 * t + leaf["phase"]))
        angle = 2 * math.pi * (leaf["turns"] * t + leaf["phase"])
        # A square that also tips over, like the leaves in the game
        wide = leaf["size"] / 2
        flat = wide * (0.35 + 0.65 * abs(math.cos(angle)))
        ca, sa = math.cos(angle / 2 + 0.5), math.sin(angle / 2 + 0.5)
        if leaf["turns"] % 2:  # half turns only close the loop for a shape that looks the same upside down
            ca, sa = math.cos(angle), math.sin(angle)
        corners = [(-wide, -flat), (wide, -flat), (wide, flat), (-wide, flat)]
        draw.polygon([(x + cx * ca - cy * sa, y + cx * sa + cy * ca) for cx, cy in corners], fill=leaf["color"])


def text_path(font_path, text, size):
    """The letters as shapes: path, left, width and top of each one."""
    font = TTFont(font_path)
    glyphs, names, scale, x = font.getGlyphSet(), font.getBestCmap(), size / font["head"].unitsPerEm, 0
    letters = []
    for letter in text:
        glyph = glyphs[names[ord(letter)]]
        pen, bounds = SVGPathPen(glyphs, ntos=lambda n: f"{n:.1f}"), BoundsPen(glyphs)
        glyph.draw(TransformPen(pen, (scale, 0, 0, -scale, 0, 0)))
        glyph.draw(bounds)
        x0, _, x1, y1 = bounds.bounds or (0, 0, 0, 0)
        letters.append({"path": pen.getCommands(), "x": x, "middle": x + (x0 + x1) / 2 * scale, "top": y1 * scale})
        x += glyph.width * scale
    return letters, x


def mix(a, b, part):
    """A color between two others."""
    one, two = (([int(c[i:i + 2], 16) for i in (1, 3, 5)]) for c in (a, b))
    return "#" + "".join(f"{round(x + (y - x) * part):02x}" for x, y in zip(one, two))


def spring(after, speed=15, calm=7):
    """0, then a push, then back to 0 with a small bounce."""
    return 1.6 * math.exp(-calm * after) * math.sin(speed * after) if after > 0 else 0


def smooth(part):
    part = min(max(part, 0), 1)
    return part * part * (3 - 2 * part)


class Logo:
    def __init__(self):
        self.letters, _ = text_path(WORD_FONT, "arete", 40 * WORD_SCALE)
        self.slogan, _ = text_path(APP / "assets/fonts/GoogleSansFlex/GoogleSansFlex-SemiBold.ttf", "Become your best.", 50)
        self.bars = [bar + "Z" for bar in MARK.split("Z")[:2]]
        (wx, wy), r = WORLD
        self.r = r * MARK_SCALE
        self.home = MARK_AT[0] + wx * MARK_SCALE, MARK_AT[1] + wy * MARK_SCALE
        self.base = MARK_AT[1] + 72 * MARK_SCALE
        self.dive, self.rise = (1262, 408), (905, 424)

        # One hop: how long it takes, where it goes and how high
        tops = [(WORD_X + l["middle"], self.base - l["top"] - self.r) for l in self.letters]
        plan = [(0.42, tops[0], 40), (0.30, tops[1], 34), (0.30, tops[2], 34), (0.30, tops[3], 34),
                (0.30, tops[4], 40), (0.52, self.dive, 74)]
        self.hops, start, place = [], 0.75, self.home
        for time, goal, height in plan:
            self.hops.append((start, time, place, goal, height))
            start, place = start + time, goal
        self.landings = [begin + time for begin, time, *_ in self.hops]
        self.splash = start
        self.out = self.splash + 0.42
        self.hops.append((self.out, 0.70, self.rise, self.home, 56))
        self.back = self.out + 0.70

    def ball(self, now):
        """Where the world is and how fast it goes, or nothing while it is under water."""
        for start, time, (x0, y0), (x1, y1), height in self.hops:
            if start <= now < start + time:
                p = (now - start) / time
                # A real throw: up and down with the same pull, from one height to the other
                peak = MARK_AT[1] - height if start == self.out else min(y0, y1) - height
                up, down = math.sqrt(y0 - peak), math.sqrt(y1 - peak)
                fall = p * (up + down) - up
                return x0 + (x1 - x0) * p, peak + fall ** 2, (x1 - x0) / time, 2 * fall * (up + down) / time
        return None if self.splash <= now < self.out else (*self.home, 0, 0)

    @staticmethod
    def blocks(place, after, life, color, count, speed, seed):
        """Small blocks that fly up and fall down again."""
        if not 0 <= after < life:
            return ""
        random, parts = np.random.default_rng(seed), []
        for i in range(count):
            way = (i + 0.5) / count * 2 - 1
            vx, vy = way * speed * random.uniform(0.6, 1), -speed * random.uniform(0.8, 1.5) * (1.15 - abs(way) * 0.6)
            size = random.uniform(9, 16) * (1 - (after / life) ** 3)
            x, y = place[0] + vx * after, place[1] + vy * after + 700 * after ** 2
            parts.append(f'<rect x="{x - size / 2:.1f}" y="{y - size / 2:.1f}" width="{size:.1f}" height="{size:.1f}" fill="{color}"/>')
        return "".join(parts)

    @staticmethod
    def rings(place, after, big):
        parts = []
        for late in (0, 0.16):
            p = (after - late) / 0.8
            if 0 < p < 1:
                wide = big * (1 - (1 - p) ** 2)
                parts.append(f'<ellipse cx="{place[0]}" cy="{place[1]}" rx="{wide:.1f}" ry="{wide * 0.2:.1f}" fill="none" '
                             f'stroke="{CREAM}" stroke-width="{5 * (1 - p) + 1:.1f}" stroke-opacity="{0.75 * (1 - p):.2f}"/>')
        return "".join(parts)

    def svg(self, now):
        parts = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}">']
        parts.append(self.rings(self.dive, now - self.splash, 120) + self.rings(self.rise, now - self.out + 0.08, 90))

        # The bars lean apart to let the world in, and close again behind it
        gate = smooth((now - self.back + 0.42) / 0.24) * (1 - smooth((now - self.back + 0.02) / 0.12))
        lean = 17 * gate - 3.5 * spring(now - self.back - 0.08) - 5 * spring(now - self.hops[0][0])
        for bar, foot, turn in zip(self.bars, ((13.5, 66.4), (67.5, 66.4)), (-0.45, 1)):
            parts.append(f'<g transform="translate({MARK_AT[0]} {MARK_AT[1]}) scale({MARK_SCALE}) '
                         f'rotate({lean * turn:.2f} {foot[0]} {foot[1]})"><path fill="{GOLD}" d="{bar}"/></g>')

        # A letter is pressed flat, turns gold and springs back
        for letter, landing in zip(self.letters, self.landings):
            after = now - landing
            flat = 0.30 * spring(after)
            lit = 0 if after < 0 else 1 - smooth((after - 0.12) / 0.5)
            middle = WORD_X + letter["middle"]
            parts.append(f'<g transform="translate({middle:.2f} {self.base:.2f}) scale({1 + flat * 0.35:.3f} {1 - flat:.3f}) '
                         f'translate({letter["x"] - letter["middle"]:.2f} 0)"><path fill="{mix(CREAM, GOLD, lit)}" d="{letter["path"]}"/></g>')
        for letter in self.slogan:
            if letter["path"]:
                parts.append(f'<path fill="{CREAM}" transform="translate({MARK_AT[0] + 4 + letter["x"]:.2f} {self.base + 82:.2f})" d="{letter["path"]}"/>')

        parts.append(self.blocks(self.dive, now - self.splash, 0.62, "#D9CFE0", 9, 210, 3))
        parts.append(self.blocks(self.rise, now - self.out, 0.55, "#D9CFE0", 7, 170, 5))
        ball = self.ball(now)
        if ball:
            x, y, vx, vy = ball
            speed = math.hypot(vx, vy)
            long = 1 + min(speed / 4000, 0.2)  # longer when it goes fast
            squash = 0.30 * spring(now - self.back)
            parts.append(f'<g transform="translate({x:.2f} {y + self.r * squash:.2f}) rotate({math.degrees(math.atan2(vy, vx)):.1f}) '
                         f'scale({long * (1 + squash):.3f} {(1 - squash) / long:.3f})"><circle fill="{GOLD}" r="{self.r:.2f}"/></g>')
        return "".join(parts) + "</svg>"


def write_banner(stills=None):
    photo, water = picture_and_water()
    leaves, logo = make_leaves(), Logo()

    def frame(i):
        t = i / FRAMES
        image = Image.fromarray(ripple(photo, water, t))
        draw_leaves(image, leaves, t)
        layer = Image.open(io.BytesIO(cairosvg.svg2png(bytestring=logo.svg(i / FPS).encode(), output_width=W, output_height=H)))
        image.paste(layer, (0, 0), layer)
        return image

    if stills:
        for i in stills:
            frame(i).save(f"/tmp/w/still-{i:03}.png")
        return

    frame(0).save(OUT / "arete-banner.png")
    # Exactly the 680 by 240 that Discord asks for: its cropper saves every frame again in full, and
    # a bigger GIF then goes over the 10 MB limit
    ffmpeg = subprocess.Popen([
        "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", "100/7", "-i", "-",
        "-vf", f"scale={W // 2}:{H // 2}:flags=lanczos,split[a][b];[a]palettegen=max_colors=128:stats_mode=full[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle",
        "-loop", "0", str(OUT / "arete-banner.gif"),
    ], stdin=subprocess.PIPE)
    for i in range(FRAMES):
        ffmpeg.stdin.write(frame(i).tobytes())
    ffmpeg.stdin.close()
    if ffmpeg.wait():
        sys.exit("ffmpeg failed")


def write_picture():
    # Discord cuts it round, so the gold goes to the edge and the mark stays inside the circle
    png('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">'
        f'<rect width="100" height="100" fill="{GOLD}"/><g transform="translate(20 20) scale(.75)">{mark(INK)}</g></svg>',
        1024).convert("RGB").save(OUT / "arete-pfp.png")


if __name__ == "__main__":
    write_picture()
    write_banner([int(a) for a in sys.argv[1:]])
