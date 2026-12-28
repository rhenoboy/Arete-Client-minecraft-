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
    "ring": '<circle cx="64" cy="64" r="54" fill="none" stroke="#fff" stroke-width="20" stroke-opacity=".3"/>'
            '<circle cx="64" cy="64" r="56" fill="none" stroke="#fff" stroke-width="13" stroke-opacity=".6"/>'
            '<circle cx="64" cy="64" r="57" fill="none" stroke="#fff" stroke-width="7"/>',
}

OUT.mkdir(parents=True, exist_ok=True)
for name, shape in SHAPES.items():
    size = 128 if name == "ring" else 64
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {size} {size}"><defs>{GLOW}</defs>{shape}</svg>'
    cairosvg.svg2png(bytestring=svg.encode(), write_to=str(OUT / f"{name}.png"), output_width=size, output_height=size)
