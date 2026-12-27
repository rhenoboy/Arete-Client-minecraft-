"""Makes the fonts for the PDF of a ticket: public/pdf/*.font and public/pdf/fonts.json.

    pip install fonttools
    python3 art/fonts.py NotoSans-Regular.ttf NotoEmoji-Regular.ttf

The letters are Google Sans Flex, cut by brand/fonts.py. Noto Sans adds Greek and Cyrillic, and Noto
Emoji the emoji. All of them have the SIL Open Font License. A .font file is a TrueType font that is
already packed the way a PDF wants it, so the bot only has to copy it.
"""

import json
import sys
import zlib
from io import BytesIO
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "discord/public/pdf"
FLEX = ROOT / "packages/oneclient_app/assets/fonts/GoogleSansFlex"
LATIN = [*range(0x20, 0x7F), *range(0xA0, 0x180), 0x192, *range(0x218, 0x21C), 0x1E9E, *range(0x2010, 0x2040), 0x20AC, 0x2122, *range(0x2190, 0x2194), 0x2212, 0x2248, 0x2260, 0x2264, 0x2265, 0xFFFD]
GREEK_CYRILLIC = [*range(0x370, 0x530)]
EMOJI = [0x203C, 0x2049, 0x2139, *range(0x2194, 0x21AB), *range(0x231A, 0x23FF), *range(0x25AA, 0x25FF), *range(0x2600, 0x27C0), *range(0x2934, 0x2936), *range(0x2B05, 0x2B56), *range(0x1F000, 0x1FB00)]


def make(name, source, letters):
    options = subset.Options()
    options.layout_features = []
    options.hinting = False
    options.glyph_names = False
    options.notdef_outline = True
    options.name_IDs = []
    options.drop_tables += ["GSUB", "GPOS", "GDEF", "STAT", "DSIG", "vhea", "vmtx", "VORG"]
    font = TTFont(source)
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=letters)
    cutter.subset(font)
    units = font["head"].unitsPerEm
    order = font.getGlyphOrder()
    widths = [round(font["hmtx"][glyph][0] * 1000 / units) for glyph in order]
    glyphs = {code: font.getGlyphID(glyph) for code, glyph in sorted(font.getBestCmap().items())}
    data = BytesIO()
    font.save(data)
    (OUT / f"{name}.font").write_bytes(zlib.compress(data.getvalue(), 9))
    head, hhea = font["head"], font["hhea"]
    scale = lambda n: round(n * 1000 / units)  # noqa: E731
    return {
        "length": len(data.getvalue()),
        "box": [scale(n) for n in (head.xMin, head.yMin, head.xMax, head.yMax)],
        "ascent": scale(hhea.ascent), "descent": scale(hhea.descent),
        "widths": widths, "glyphs": glyphs,
    }  # fmt: skip


def main():
    noto, emoji = sys.argv[1:]
    OUT.mkdir(parents=True, exist_ok=True)
    fonts = {
        "regular": make("regular", FLEX / "GoogleSansFlex-Regular.ttf", LATIN),
        "bold": make("bold", FLEX / "GoogleSansFlex-Bold.ttf", LATIN),
        "more": make("more", noto, GREEK_CYRILLIC),
        "emoji": make("emoji", emoji, EMOJI),
    }
    (OUT / "fonts.json").write_text(json.dumps(fonts, separators=(",", ":")) + "\n")


main()
