#!/usr/bin/env python3
"""Draws the small white pictures that the PvP effects are made of. The game gives them their color.

Needs: pip install cairosvg
"""
import pathlib

import cairosvg

OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/arete/textures/particle"
GLOW = ('<radialGradient id="g"><stop offset="0" stop-color="#fff"/><stop offset=".22" stop-color="#fff" stop-opacity=".95"/>'
        '<stop offset=".45" stop-color="#fff" stop-opacity=".35"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>')
SOFT = '<circle cx="32" cy="32" r="32" fill="url(#g)" opacity=".45"/>'
SHAPES = {
    "spark": '<circle cx="32" cy="32" r="32" fill="url(#g)"/>',
    "shard": SOFT + '<path d="M32 4L45 30 32 60 19 30z" fill="#fff"/><path d="M32 4L45 30 32 35z" fill="#c9c9c9"/>'
                    '<path d="M32 60L45 30 32 35z" fill="#a4a4a4"/><path d="M32 60L19 30 32 35z" fill="#dedede"/>',
    "star": SOFT + '<path d="M32 3Q35 29 61 32 35 35 32 61 29 35 3 32 29 29 32 3z" fill="#fff"/>',
    "heart": SOFT + '<path d="M32 55C8 38 7 25 11 18c5-8 17-7 21 2 4-9 16-10 21-2 4 7 3 20-21 37z" fill="#fff"/>',
    "bubble": '<circle cx="32" cy="32" r="25" fill="#fff" fill-opacity=".16" stroke="#fff" stroke-width="5"/>'
              '<path d="M18 28a15 15 0 0 1 11-11" fill="none" stroke="#fff" stroke-width="5" stroke-linecap="round"/>',
    "bolt": SOFT + '<path d="M38 3L15 36h14l-5 25 25-35H34z" fill="#fff"/>',
    "petal": SOFT + '<path d="M32 60C10 44 12 20 25 5l7 8 7-8c13 15 15 39-7 55z" fill="#fff"/>'
                    '<path d="M32 58C27 42 28 28 32 16c4 12 5 26 0 42z" fill="#cfcfcf"/>',
    "pixel": '<path d="M14 14h36v36H14z" fill="#fff"/><path d="M14 44h36v6H14zM44 14h6v36h-6z" fill="#c4c4c4"/>',
    "slash": '<path d="M4 82C12 30 44 6 72 8c30 2 50 30 53 62C110 40 90 26 68 27 42 28 18 48 4 82z" fill="#fff" fill-opacity=".28"/>'
             '<path d="M8 76C18 34 46 13 72 15c26 2 44 24 50 50C108 38 90 21 68 21 44 21 22 44 8 76z" fill="#fff"/>',
    "ring": '<circle cx="64" cy="64" r="54" fill="none" stroke="#fff" stroke-width="20" stroke-opacity=".3"/>'
            '<circle cx="64" cy="64" r="56" fill="none" stroke="#fff" stroke-width="13" stroke-opacity=".6"/>'
            '<circle cx="64" cy="64" r="57" fill="none" stroke="#fff" stroke-width="7"/>',
}

OUT.mkdir(parents=True, exist_ok=True)
for name, shape in SHAPES.items():
    size = 128 if name in ("ring", "slash") else 64
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {size} {size}"><defs>{GLOW}</defs>{shape}</svg>'
    cairosvg.svg2png(bytestring=svg.encode(), write_to=str(OUT / f"{name}.png"), output_width=size, output_height=size)
