#!/usr/bin/env python3
"""Draws the moving banner of every channel and the icons the bot uses in its messages.

A banner is one real Minecraft picture from data/arete/versions/art. The rounded steps of the
launcher lie over it like colored glass. The dot of the logo hops down the steps and back up.

Needs: pip install pillow cairosvg numpy scipy, and ffmpeg.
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
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont, ImageOps
from scipy import ndimage

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent.parent
PUBLIC = HERE.parent / "public"
PHOTOS = ROOT / "data/arete/versions/art"
FONT = ROOT / "packages/oneclient_app/assets/fonts/GoogleSansFlex/GoogleSansFlex-WideBold.ttf"
GOLD, CREAM, PLUM = "#F4B942", "#FBF6EA", "#43203F"

W, H, S = 960, 240, 2  # size, and how much bigger it is drawn
FPS, SECONDS = 25, 3.6
STEPS = [(470, 66), (578, 124), (686, 182)]  # where every step ends, and how high it is
EDGE, ROUND = 362, 24  # where the first hop lands, and how round the corners are
MIDDLE = 153  # height of the title
BALL = 13

# name: title, the two colors of the glass, picture, and which part of it (middle x and y, and zoom)
BANNERS = {
    "welcome": ("Welcome", "#5B3A6E", "#E08A4A", "26.3", 0.50, 0.50, 1.0),
    "rules": ("Rules", "#1E5A50", "#8FA63F", "1.8.9", 0.50, 0.62, 1.0),
    "roles": ("Your pings", "#5A3F86", "#E58BB0", "26.1.2", 0.90, 0.62, 1.25),
    "announcements": ("News", "#2F4A8F", "#C58FC4", "26.4.1", 0.50, 0.66, 1.0),
    "peeks": ("Sneak peeks", "#3A3F6B", "#E0A060", "26.2", 0.30, 0.55, 1.25),
    "releases": ("Releases", "#6A2E3E", "#E0803C", "1.21.1", 0.50, 0.50, 1.0),
    "safe": ("Is it safe?", "#12505E", "#4FAE7C", "1.21.11", 0.50, 0.50, 1.0),
    "hello": ("New members", "#3E5A34", "#E0B25A", "26.1.2", 0.15, 0.60, 1.3),
    "general": ("General", "#2B5F7A", "#7DB36A", "1.8.9", 0.80, 0.42, 1.35),
    "screenshots": ("Screenshots", "#4C4A2A", "#E0A030", "26.2", 0.50, 0.48, 1.0),
    "ideas": ("Ideas", "#4A3A8C", "#D78AC8", "default", 0.0, 0.55, 1.3),
    "help": ("Help", "#24508F", "#5FB4C9", "1.21.11", 0.75, 0.30, 1.2),
    "ask": ("Ask Arete", "#1F4E6B", "#8FB8D8", "26.4.1", 0.25, 0.60, 1.3),
    "admin": ("Admin panel", "#2E3350", "#C99A4A", "26.2", 0.62, 0.62, 1.15),
    "trap": ("Don't type here", "#4A1F2E", "#C9473F", "1.21.1", 0.30, 0.55, 1.3),
    "ticketlogs": ("Ticket logs", "#24406E", "#7FA9D8", "1.21.11", 0.25, 0.60, 1.25),
    "bugs": ("Bug reports", "#6E2A48", "#E0684A", "26.3", 0.90, 0.80, 1.4),
}

# The channels of the apps: name, two colors, photo
APPS = {
    "mc": ("MC", "#2F5A34", "#C9A24A", "1.8.9"),
    "rblx": ("RBLX", "#2A4F7A", "#7FB4D8", "1.21.11"),
    "dc": ("DC", "#3A3F8C", "#A9A0E0", "26.4.1"),
    "sp": ("SP", "#17574A", "#8FBF7A", "26.1.2"),
}
# What is in them: title, icon, and which part of the photo (x, y, zoom)
KINDS = {
    "about": ("Arete {}", None, 0.60, 0.50, 1.1),
    "news": ("{} news", "announcements", 0.25, 0.45, 1.3),
    "peeks": ("{} sneak peeks", "peeks", 0.45, 0.70, 1.5),
    "releases": ("{} releases", "releases", 0.85, 0.35, 1.5),
    "chat": ("{} chat", "chat", 0.90, 0.60, 1.35),
}
ICONS = {}
for app, (short, left, right, picture) in APPS.items():
    for kind, (title, drawing, *part) in KINDS.items():
        if app == "mc" and kind not in ("about", "news", "chat"):
            continue
        BANNERS[f"{kind}-{app}"] = (title.format(short), left, right, picture, *part)
        ICONS[f"{kind}-{app}"] = drawing or f"{kind}-{app}"
for name, title, drawing, *part in (("mods-mc", "MC mods", "mods", 0.15, 0.60, 1.5), ("packs-mc", "MC packs", "screenshots", 0.40, 0.70, 1.6),
                                    ("pvp-mc", "MC PvP", "game", 0.75, 0.55, 1.6), ("servers-mc", "MC servers", "general", 0.30, 0.35, 1.5),
                                    ("fps-mc", "MC FPS", "numbers", 0.95, 0.40, 1.7), ("games-rblx", "RBLX games", "game", 0.10, 0.65, 1.5), ("fps-rblx", "RBLX FPS", "numbers", 0.70, 0.75, 1.6),
                                    ("tips-dc", "DC tips", "mods", 0.10, 0.70, 1.6), ("music-sp", "SP playlists", "about-sp", 0.95, 0.65, 1.6)):
    _, left, right, picture = APPS[name.split("-")[1]]
    BANNERS[name] = (title, left, right, picture, *part)
    ICONS[name] = drawing


def icon(name, color, size):
    svg = (HERE / f"icons/{name}.svg").read_text().replace("currentColor", color)
    data = cairosvg.svg2png(bytestring=svg.encode(), output_width=size, output_height=size)
    return Image.open(io.BytesIO(data)).convert("RGBA")


def photo(name, x, y, zoom):
    image = Image.open(PHOTOS / f"{name}.jpg").convert("RGB")
    width, height = W * S, H * S
    scale = zoom * width / image.width
    image = image.resize((round(image.width * scale), round(image.height * scale)), Image.LANCZOS)
    left = min(max(round(image.width * x - width / 2), 0), image.width - width)
    top = min(max(round(image.height * y - height / 2), 0), image.height - height)
    return image.crop((left, top, left + width, top + height))


def steps_mask():
    """The panel with its steps, every corner round, also the inner ones."""
    mask = Image.new("L", (W * S, H * S), 0)
    draw = ImageDraw.Draw(mask)
    for right, top in STEPS:
        draw.rectangle((0, top * S, right * S, H * S), fill=255)
    # Blurring and cutting at the middle rounds inner and outer corners alike
    big = Image.new("L", (W * S + 400, H * S + 400), 0)
    big.paste(mask.crop((0, 0, W * S, 1)).resize((W * S, 200)), (200, 0))
    big.paste(mask.crop((0, H * S - 1, W * S, H * S)).resize((W * S, 200)), (200, H * S + 200))
    big.paste(mask, (200, 200))
    big.paste(big.crop((200, 0, 201, H * S + 400)).resize((200, H * S + 400)), (0, 0))
    big = big.filter(ImageFilter.GaussianBlur(ROUND * S / 2.2)).point(lambda v: min(255, max(0, (v - 128) * 14 + 128)))
    return big.crop((200, 200, 200 + W * S, 200 + H * S))


def glass(image, left, right):
    """The picture out of focus, with a color that changes from one side of the steps to the other."""
    far = STEPS[-1][0] * S
    soft = image.resize((W, H), Image.BOX).filter(ImageFilter.GaussianBlur(6)).resize(image.size, Image.BICUBIC)
    slope = Image.linear_gradient("L").rotate(90).resize((far, H * S))
    slope = ImageOps.mirror(slope) if slope.getpixel((0, 0)) > 128 else slope
    ramp = Image.new("L", image.size, 255)
    ramp.paste(slope, (0, 0))
    tint = Image.composite(Image.new("RGB", image.size, right), Image.new("RGB", image.size, left), ramp)
    colored = Image.blend(soft, tint, 0.42)
    # Darker at the left, where the title is
    dark = ramp.point(lambda v: round(80 * (1 - v / 255)) + 26)
    colored.paste("#17151A", (0, 0), dark)
    return colored


def background(name):
    title, left, right, picture, x, y, zoom = BANNERS[name]
    image = photo(picture, x, y, zoom)
    mask = steps_mask()
    panel = glass(image, left, right)
    shadow = mask.filter(ImageFilter.GaussianBlur(12 * S)).point(lambda v: v * 0.4)
    image.paste("#17151A", (0, 0), shadow)
    # A thin light edge, like glass has
    image.paste(Image.blend(panel, Image.new("RGB", image.size, CREAM), 0.45), (0, 0), mask)
    inside = ImageChops.offset(mask, -round(1.5 * S), round(1.5 * S))
    image.paste(panel, (0, 0), ImageChops.darker(mask, inside))

    draw = ImageDraw.Draw(image)
    middle, radius = (84 * S, MIDDLE * S), 40 * S
    draw.ellipse((middle[0] - radius, middle[1] - radius, middle[0] + radius, middle[1] + radius), fill="#17151A")
    drawing = icon(ICONS.get(name, name), GOLD, 40 * S)
    image.paste(drawing, (middle[0] - 20 * S, middle[1] - 20 * S), drawing)
    font = ImageFont.truetype(str(FONT), 41 * S)
    draw.text((146 * S, MIDDLE * S), title, font=font, fill=CREAM, anchor="lm")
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


def cherries():
    """The cherry trees, and a mask of the land, so that something can stand behind it."""
    image = Image.open(PHOTOS / "26.1.2.jpg").convert("RGB")
    pixels = np.asarray(image).astype(int)
    sky = ndimage.median_filter(((pixels.mean(2) > 168) & (pixels.max(2) - pixels.min(2) < 60)).astype("uint8"), 7) > 0
    sky[720:] = False
    # Sky touches the top and land touches the bottom, so a light spot in a tree and a dark cloud are neither
    parts, _ = ndimage.label(sky)
    parts, _ = ndimage.label(~np.isin(parts, np.setdiff1d(parts[2], 0)))
    land = np.isin(parts, np.setdiff1d(parts[-1], 0))
    return image, Image.fromarray((land * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(0.8))


def cover():
    """The picture of an event: the name behind the trees, like on the website."""
    image, front = cherries()
    with_word = image.copy()
    font = ImageFont.truetype(str(FONT), 400)
    ImageDraw.Draw(with_word).text((image.width / 2, 545), "arete", font=font, fill=PLUM, anchor="ms")
    with_word.paste(image, (0, 0), front)
    top = 130
    with_word.crop((0, top, 1920, top + 768)).resize((1600, 640), Image.LANCZOS).save(PUBLIC / "event.jpg", quality=86)


# The pictures for new members, with the word behind the land of the website's pictures:
# the color of the word, its size, where it stands (middle x, bottom y), and the top of the part that is used
HELLO = {
    "26.1.2": ("#43203F", 290, 960, 500, 130),
    "26.3": ("#5A2A1E", 290, 900, 560, 190),
    "1.8.9": ("#1F3A2A", 290, 900, 395, 20),
    "lake": ("#4A2230", 275, 850, 335, 40),
}


def hello():
    """One picture for each of these, 1200 wide. The bot takes turns with them."""
    for i, (name, (color, size, x, y, top)) in enumerate(HELLO.items(), 1):
        image = Image.open(ROOT / f"website/public/img/{name}-1920.webp").convert("RGB")
        front = Image.open(ROOT / f"website/public/img/{name}-front-1920.webp").convert("RGBA")
        ImageDraw.Draw(image).text((x, y), "welcome", font=ImageFont.truetype(str(FONT), size), fill=color, anchor="ms")
        image.paste(front, (0, 0), front)
        image.crop((0, top, 1920, top + 640)).resize((1200, 400), Image.LANCZOS).save(PUBLIC / f"hello-{i}.jpg", quality=86)


def profile():
    """The moving banner of the bot's profile. The dot of the logo hops over the letters and back, and petals fall."""
    wide, high, count = 680, 240, 72
    left, top, zoom = 250, 168, 2.1  # which part of the picture, and how many of its pixels are one in the banner
    box = (left, top, round(left + wide * zoom), round(top + high * zoom))
    image, front = cherries()
    size, base, middle = 250, 486, 1165  # of the word. The profile picture covers the lower left
    font = ImageFont.truetype(str(FONT), size)
    with_word = image.copy()
    draw = ImageDraw.Draw(with_word)
    draw.text((middle, base), "arete", font=font, fill=PLUM, anchor="ms")
    start = middle - font.getlength("arete") / 2
    spots = []
    for i, letter in enumerate("arete"):
        x = start + font.getlength("arete"[:i])
        a, t, b, _ = draw.textbbox((x, base), letter, font=font, anchor="ls")
        spots.append(((a + b) / 2, t))
    stops = [0, 1, 2, 3, 4, 3, 2, 1, 0]
    ball_size = 21
    rng = np.random.default_rng(4)
    petals = [(rng.uniform(0, 1), rng.uniform(0, 1), rng.integers(1, 3), rng.uniform(5, 9), rng.uniform(0, 6.28)) for _ in range(16)]
    frames = []
    for n in range(count):
        t = n / count
        hop = t * 8
        i = int(hop)
        (xa, ya), (xb, yb), u = spots[stops[i]], spots[stops[i + 1]], hop - i
        rest = 0.24
        v = min(1, max(0, (u - rest / 2) / (1 - rest)))
        ground = 1 - min(1, min(u, 1 - u) / (rest / 2))
        flat = 0.24 * math.sin(math.pi / 2 * ground)
        x = xa + (xb - xa) * v
        y = ya + (yb - ya) * v - 4 * v * (1 - v) * (46 + abs(yb - ya) * 0.5)
        w, h = ball_size * (1 + flat * 0.7), ball_size * (1 - flat)
        one = with_word.copy()
        ImageDraw.Draw(one).ellipse((x - w, y - 2 * h, x + w, y), fill=GOLD)
        one.paste(image, (0, 0), front)
        one = one.convert("RGBA")
        layer = Image.new("RGBA", one.size)
        pen = ImageDraw.Draw(layer)
        for px, py, speed, big, turn in petals:
            down = (py + t * speed) % 1
            cx = box[0] + ((px - down * 0.35) % 1) * (box[2] - box[0]) + 14 * math.sin(turn + 2 * math.pi * 2 * t)
            cy = box[1] - 20 + down * (box[3] - box[1] + 40)
            tilt = abs(math.sin(turn + 2 * math.pi * 3 * t))
            pen.ellipse((cx - big, cy - big * (0.35 + 0.4 * tilt), cx + big, cy + big * (0.35 + 0.4 * tilt)), fill=(255, 214, 232, 235))
        one = Image.alpha_composite(one, layer).convert("RGB")
        frames.append(one.crop(box).resize((wide, high), Image.LANCZOS))
    encoder = subprocess.Popen(
        ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{wide}x{high}", "-r", "20", "-i", "-",
         "-lavfi", "split[a][b];[a]palettegen=stats_mode=full[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle",
         str(PUBLIC / "profile.gif")], stdin=subprocess.PIPE)
    for one in frames:
        encoder.stdin.write(one.tobytes())
    encoder.stdin.close()
    if encoder.wait():
        raise SystemExit("ffmpeg could not write the profile")


# The icon behind the name of a role: a round one like the logo, in the color of the role. Drawn on 100 by 100
ROLE_ICONS = {
    "founder": ("#F4B942", "#FF8A4C", '<path d="M25 69 L20 36 L37 48 L50 27 L63 48 L80 36 L75 69 Z"/>'),
    "artist": ("#9B7BE8", "#CDB2FF", '<g transform="rotate(45 50 50)"><path d="M50 8 C60 20 63 27 63 36 C63 43 60 47 57 50 L43 50 C40 47 37 43 37 36 C37 27 40 20 50 8Z"/><path d="M50 65 L50 86" stroke-width="17"/></g>'),
    "team": ("#4F9BE8", "#9FDCF7", '<path d="M50 23 L74 32 L74 50 C74 65 63 75 50 80 C37 75 26 65 26 50 L26 32 Z"/>'),
    "creator": ("#5FAE4E", "#BFE07A", '<path d="M38 28 L74 50 L38 72 Z"/>'),
    "bughunter": ("#E0584F", "#FF9E7A", '<ellipse cx="50" cy="56" rx="15" ry="20" stroke-width="4"/><g fill="none" stroke-width="7"><path d="M42 32 L35 22 M58 32 L65 22 M36 46 L23 38 M64 46 L77 38 M34 58 L20 58 M66 58 L80 58 M37 69 L25 78 M63 69 L75 78"/></g>'),
    "early": ("#2FB8A6", "#A5EBCB", '<path d="M50 23 L58 41 L77 43 L63 56 L67 75 L50 65 L33 75 L37 56 L23 43 L42 41 Z"/>'),
    "early-all": ("#E07A45", "#FFD08A", '<path d="M50 23 L58 41 L77 43 L63 56 L67 75 L50 65 L33 75 L37 56 L23 43 L42 41 Z"/>'),
    "early-rblx": ("#4F93D8", "#B5DCFF", '<path d="M50 23 L58 41 L77 43 L63 56 L67 75 L50 65 L33 75 L37 56 L23 43 L42 41 Z"/>'),
    "early-dc": ("#7F8CE0", "#C9CFFF", '<path d="M50 23 L58 41 L77 43 L63 56 L67 75 L50 65 L33 75 L37 56 L23 43 L42 41 Z"/>'),
    "early-sp": ("#3FA866", "#B8EFB4", '<path d="M50 23 L58 41 L77 43 L63 56 L67 75 L50 65 L33 75 L37 56 L23 43 L42 41 Z"/>'),
    "shakespeare": ("#B08A5E", "#F0DCB4", '<g fill="none" stroke-width="7"><path d="M57 68 A8 8 0 0 1 51 71 L31 71 L31 51 A8 8 0 0 1 33 45 L51 27 A17 17 0 0 1 75 51 Z" fill="#121214"/><path d="M31 71 L22 80"/><path d="M66 36 L36 66 M64 55 L48 55" stroke="#E2C99A" stroke-width="5"/></g>'),
    "booster": ("#AEBBD0", "#F4F7FC", '<path d="M35 31 L65 31 L79 47 L50 77 L21 47 Z"/>'),
}


def role_icons():
    for name, (color, second, shape) in ROLE_ICONS.items():
        svg = f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stop-color="{color}"/><stop offset="1" stop-color="{second}"/></linearGradient></defs><circle cx="50" cy="50" r="50" fill="url(#g)"/>
            <g fill="#121214" stroke="#121214" stroke-width="6" stroke-linejoin="round" stroke-linecap="round">{shape}</g></svg>'''
        cairosvg.svg2png(bytestring=svg.encode(), output_width=128, output_height=128, write_to=str(PUBLIC / f"role-{name}.png"))


def emoji():
    """The gold icons on the buttons, in one file: the bot may only do so many requests."""
    icons = {}
    for file in (HERE / f"icons/{name}.svg" for name in ("announcements", "bugs", "channels", "crash", "event", "feather", "game", "help", "ideas", "launcher", "lock", "members", "mods", "numbers", "other", "releases", "signin", "tag", "wave")):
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
    cover()
    profile()
    role_icons()
    emoji()
    hello()
