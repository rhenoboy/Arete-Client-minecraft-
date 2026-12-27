#!/usr/bin/env python3
"""Draws the Arete logo, wordmark and app icons.

The mark is an A out of the launcher's own shapes: two round bars, like the buttons, that hold
each other up, and one round world between them.

Needs: pip install pillow cairosvg fonttools
Run from anywhere: python3 brand/make.py
"""
import io
import math
import pathlib

import cairosvg
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
APP = ROOT / "packages/oneclient_app"
WORD_FONT = APP / "assets/fonts/GoogleSansFlex/GoogleSansFlex-WideBold.ttf"
INK = "#121214"
GOLD = "#F2BB4B"

# The mark, in a box of 80 by 80
BAR = 11  # half as thick as a bar
GAP = 4.2  # between the two bars
CORNER = 4  # where the right bar is cut
LEFT = (13.5, 66.4), (38, 13.6)
RIGHT = (67.5, 66.4), (40, 13.6)
WORLD = (41, 63.4), 8


def at(x, y):
    return f"{x:.2f} {y:.2f}"


def side(start, end, distance):
    """The line `distance` to the right of a bar, as a point on it and its direction."""
    (x0, y0), (x1, y1) = start, end
    length = math.hypot(x1 - x0, y1 - y0)
    dx, dy = (x1 - x0) / length, (y1 - y0) / length
    return (x0 - dy * distance, y0 + dx * distance), (dx, dy)


def cross(a, b):
    ((ax, ay), (adx, ady)), ((bx, by), (bdx, bdy)) = a, b
    t = ((bx - ax) * bdy - (by - ay) * bdx) / (adx * bdy - ady * bdx)
    return ax + adx * t, ay + ady * t


def corner(before, point, after):
    """A line to `point` that turns to `after` with a round corner."""
    (x, y), ends = point, []
    for ox, oy in (before, after):
        length = math.hypot(ox - x, oy - y)
        ends.append(((ox - x) / length, (oy - y) / length))
    (ux, uy), (wx, wy) = ends
    away = CORNER / math.tan(math.acos(ux * wx + uy * wy) / 2)
    return (
        f"L{at(x + ux * away, y + uy * away)}"
        f"A{CORNER} {CORNER} 0 0 0 {at(x + wx * away, y + wy * away)}"
    )


def make_mark():
    (a, _), (b, _) = side(*LEFT, BAR), side(*LEFT, -BAR)
    c, d = side(*LEFT[::-1], BAR)[0], side(*LEFT[::-1], -BAR)[0]
    left = f"M{at(*b)}L{at(*c)}A{BAR} {BAR} 0 0 1 {at(*d)}L{at(*a)}A{BAR} {BAR} 0 0 1 {at(*b)}Z"

    # The right bar stops just before the left one
    cut, outer, inner = side(*LEFT, BAR + GAP), side(*RIGHT, BAR), side(*RIGHT, -BAR)
    top, bend = cross(cut, outer), cross(cut, inner)
    right = (
        f"M{at(*outer[0])}{corner(outer[0], top, bend)}{corner(top, bend, inner[0])}"
        f"L{at(*inner[0])}A{BAR} {BAR} 0 0 0 {at(*outer[0])}Z"
    )

    (x, y), r = WORLD
    world = f"M{at(x - r, y)}A{r} {r} 0 0 1 {at(x + r, y)}A{r} {r} 0 0 1 {at(x - r, y)}Z"
    return left + right + world


MARK = make_mark()


def mark(color):
    return f'<path fill="{color}" d="{MARK}"/>'


def png(svg, size):
    data = cairosvg.svg2png(bytestring=svg.encode(), output_width=size, output_height=size)
    return Image.open(io.BytesIO(data)).convert("RGBA")


def write_logo():
    (APP / "assets/icons/icon-logo.svg").write_text(
        '<svg width="80" height="80" viewBox="0 0 80 80" fill="none" xmlns="http://www.w3.org/2000/svg">'
        + mark("currentColor")
        + "</svg>\n"
    )

    # The letters are saved as shapes, so the wordmark needs no font
    font = TTFont(WORD_FONT)
    glyphs, names = font.getGlyphSet(), font.getBestCmap()
    scale = 40 / font["head"].unitsPerEm
    bounds = BoundsPen(glyphs)
    glyphs["t"].draw(bounds)
    top, middle = bounds.bounds[3], font["OS/2"].sxHeight / 2
    # As much room below the letters as the t sticks out above, so they sit in the middle
    height = 2 * (top - middle)
    pen, x = SVGPathPen(glyphs, ntos=lambda n: f"{n:.1f}".rstrip("0").rstrip(".")), 0
    for letter in "arete":
        glyph = glyphs[names[ord(letter)]]
        glyph.draw(TransformPen(pen, (scale, 0, 0, -scale, x * scale, top * scale)))
        x += glyph.width
    width, height = x * scale, height * scale
    (APP / "assets/logo.svg").write_text(
        f'<svg width="{width:.1f}" height="{height:.1f}" viewBox="0 0 {width:.1f} {height:.1f}" '
        f'fill="none" xmlns="http://www.w3.org/2000/svg"><path fill="currentColor" d="{pen.getCommands()}"/></svg>\n'
    )
    print(f"wordmark is {width:.1f} by {height:.1f}")


def write_pixel_logo():
    """The mark in blocks, for the Minecraft theme."""
    cells, shades = 20, png(
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 80 80">' + mark("#000") + "</svg>", 200
    ).getchannel("A").resize((20, 20), Image.BOX)
    rects = []
    for y in range(cells):
        row = [shades.getpixel((x, y)) > 150 for x in range(cells)] + [False]
        start = None
        for x, filled in enumerate(row):
            if filled and start is None:
                start = x
            elif not filled and start is not None:
                rects.append(f'<rect x="{start}" y="{y}" width="{x - start}" height="1"/>')
                start = None
    (APP / "assets/icons/pixel/icon-logo.svg").write_text(
        f'<svg width="{cells}" height="{cells}" viewBox="0 0 {cells} {cells}" fill="currentColor" '
        f'xmlns="http://www.w3.org/2000/svg">{"".join(rects)}</svg>\n'
    )


def icon_svg(radius):
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">'
        f'<rect width="100" height="100" rx="{radius}" fill="{GOLD}"/>'
        f'<g transform="translate(18 18) scale(.8)">{mark(INK)}</g></svg>'
    )


def write_icons():
    out = APP / "icons"
    svg = icon_svg(30)
    for name, size in {
        "32x32.png": 32, "64x64.png": 64, "128x128.png": 128, "128x128@2x.png": 256,
        "512x512.png": 512, "icon.png": 512, "StoreLogo.png": 50,
    }.items():
        png(svg, size).save(out / name)
    big = png(svg, 1024)
    big.save(out / "icon.ico", sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
    big.save(out / "icon.icns")
    tray = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 80 80">{mark(GOLD)}</svg>'
    png(tray, 64).save(out / "tray.png")


if __name__ == "__main__":
    write_logo()
    write_pixel_logo()
    write_icons()
