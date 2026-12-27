#!/usr/bin/env python3
"""Turns the launcher's icons and logo into white pictures for the mod, and the mod's own from the folder `icons`.

Needs: pip install cairosvg
"""
import pathlib

import cairosvg

HERE = pathlib.Path(__file__).resolve().parent
ICONS = HERE.parent / "packages/oneclient_app/assets/icons"
OUT = HERE / "src/main/resources/assets/arete/icon"
NAMES = {
    "logo": "icon-logo", "play": "play-filled", "plus": "plus", "close": "x-close", "check": "check",
    "options": "settings-01", "sliders": "sliders-04", "language": "globe-01", "accessibility": "eye",
    "friends": "users-01", "mods": "grid", "realms": "cube-01", "leave": "log-out-01", "stats": "bar-chart-square-02",
    "advancements": "check-circle", "world": "settings-04", "link": "link-03", "move": "maximize-01", "back": "arrow-left",
    "lan": "share-01", "letters": "paragraph-wrap", "round": "brush-01",
}

OUT.mkdir(parents=True, exist_ok=True)
for name, source in NAMES.items():
    svg = (ICONS / f"{source}.svg").read_text().replace("currentColor", "#fff")
    size = 512 if name == "logo" else 128
    cairosvg.svg2png(bytestring=svg.encode(), write_to=str(OUT / f"{name}.png"), output_width=size, output_height=size)

for own in (HERE / "icons").glob("*.svg"):
    svg = own.read_text().replace("currentColor", "#fff")
    cairosvg.svg2png(bytestring=svg.encode(), write_to=str(OUT / f"{own.stem}.png"), output_width=128, output_height=128)

# The gold logo in front of names is a letter in a font of its own
svg = (ICONS / "icon-logo.svg").read_text().replace("currentColor", "#F2BB4B")
(OUT.parent / "textures/font").mkdir(parents=True, exist_ok=True)
cairosvg.svg2png(bytestring=svg.encode(), write_to=str(OUT.parent / "textures/font/logo.png"), output_width=32, output_height=32)
