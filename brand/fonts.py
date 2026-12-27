"""Cuts the launcher's round fonts out of Google Sans Flex.

    pip install fonttools
    python3 brand/fonts.py GoogleSansFlex.ttf

The variable font is on https://github.com/google/fonts (ofl/googlesansflex). It has an
axis for how round the letters are, which is all the way up here.
"""

import sys
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

OUT = Path(__file__).parents[1] / "packages/oneclient_app/assets/fonts/GoogleSansFlex"

TEXT = {"ROND": 100, "wdth": 100, "opsz": 15, "slnt": 0}
WIDE = {"ROND": 100, "wdth": 128, "opsz": 40, "slnt": 0}
CUTS = {
    "Regular": TEXT | {"wght": 420},
    "Medium": TEXT | {"wght": 540},
    "SemiBold": TEXT | {"wght": 640},
    "Bold": TEXT | {"wght": 730},
    "WideBold": WIDE | {"wght": 800},
}
WEIGHTS = {"Regular": 400, "Medium": 500, "SemiBold": 600, "Bold": 700, "WideBold": 700}

# Latin, punctuation, currency, arrows and maths. Other scripts come from the system
LETTERS = [
    *range(0x20, 0x250), 0x259, *range(0x2B0, 0x370), *range(0x1E00, 0x1F00),
    *range(0x2000, 0x2070), *range(0x2070, 0x20D0), *range(0x2100, 0x2200),
    *range(0x2200, 0x2300), 0x25CF, 0x2713,
]  # fmt: skip


def cut(source, name, axes):
    font = TTFont(source)
    instancer.instantiateVariableFont(font, axes, inplace=True)
    font["OS/2"].usWeightClass = WEIGHTS[name]

    options = subset.Options()
    options.layout_features = ["kern", "liga", "calt", "ccmp", "locl", "mark", "mkmk", "tnum"]
    options.name_IDs = ["*"]
    options.notdef_outline = True
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=LETTERS)
    cutter.subset(font)

    family = "Google Sans Flex Wide" if name == "WideBold" else "Google Sans Flex"
    style = name.removeprefix("Wide")
    for record in font["name"].names:
        text = {1: family, 2: style, 4: f"{family} {style}", 16: family, 17: style}.get(record.nameID)
        if record.nameID == 6:
            text = f"{family.replace(' ', '')}-{style}"
        if text:
            record.string = text

    path = OUT / f"GoogleSansFlex-{name}.ttf"
    font.save(path)
    print(path.name, path.stat().st_size // 1024, "KB")


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    for name, axes in CUTS.items():
        cut(sys.argv[1], name, axes)
