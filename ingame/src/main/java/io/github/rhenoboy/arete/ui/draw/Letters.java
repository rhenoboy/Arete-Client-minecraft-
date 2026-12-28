package io.github.rhenoboy.arete.ui.draw;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the launcher's letters in the exact size of the screen, so they stay sharp at every GUI scale. Minecraft's own
 * fonts are not there yet while the game loads, these are.
 */
public enum Letters {
    MEDIUM("medium"), SEMI("semibold"), WIDE("widebold");

    /** Above this size a sheet only holds the letters it needs. */
    private static final int BIG = 40;
    private static final int KEEP = 24;
    private static final String COMMON = common();
    private static final int LINES = 512;
    private static final Map<Key, Sheet> SHEETS = new LinkedHashMap<>(16, 0.75f, true);

    private final String file;
    private STBTTFontinfo font;
    private ByteBuffer data;
    private final LinkedHashMap<String, Line> lines = new LinkedHashMap<>(16, 0.75f, true);

    Letters(String file) {
        this.file = file;
    }

    private record Key(Letters face, int size, String letters) {
    }

    record Glyph(int u, int v, int w, int h, int x, int y) {
    }

    record Sheet(Identifier texture, int width, int height, Map<Integer, Glyph> glyphs) {
    }

    private static String common() {
        StringBuilder out = new StringBuilder();
        for (int c = 0x20; c < 0x180; c++) {
            if (c < 0x7F || c > 0xA0) {
                out.append((char) c);
            }
        }
        return out.append("\u2013\u2014\u2018\u2019\u201C\u201D\u2026\u2022\u20AC").toString();
    }

    private STBTTFontinfo font() {
        if (this.font == null) {
            try {
                byte[] file = Pixels.bytesOfMod("font/" + this.file + ".ttf");
                this.data = MemoryUtil.memAlloc(file.length).put(file).flip();
                this.font = STBTTFontinfo.create();
                if (!STBTruetype.stbtt_InitFont(this.font, this.data)) {
                    throw new IOException("not a font");
                }
            } catch (IOException e) {
                throw new IllegalStateException("Arete UI misses its letters", e);
            }
        }
        return this.font;
    }

    /** What is known of a text, so the next frame does not have to ask the font again. Widths are in font units. */
    private record Line(boolean known, boolean common, int[] points, int[] widths, long width) {
    }

    private Line line(String text) {
        Line line = this.lines.get(text);
        if (line == null) {
            int[] points = text.codePoints().toArray(), widths = new int[points.length];
            boolean known = true, common = true;
            long width = 0;
            for (int i = 0; i < points.length; i++) {
                known &= this.has(points[i]);
                common &= COMMON.indexOf(points[i]) >= 0;
                widths[i] = this.advance(points[i], i + 1 < points.length ? points[i + 1] : -1);
                width += widths[i];
            }
            line = new Line(known, common, points, widths, width);
            this.lines.put(text, line);
            if (this.lines.size() > LINES) {
                this.lines.pollFirstEntry();
            }
        }
        return line;
    }

    /** If every letter is in the font. Names in other scripts fall back to Minecraft's letters. */
    boolean has(String text) {
        return this.line(text).known;
    }

    int[] points(String text) {
        return this.line(text).points;
    }

    int[] widths(String text) {
        return this.line(text).widths;
    }

    boolean has(int letter) {
        return STBTruetype.stbtt_FindGlyphIndex(this.font(), letter) != 0;
    }

    float scale(int size) {
        return STBTruetype.stbtt_ScaleForMappingEmToPixels(this.font(), size);
    }

    private int advance(int c, int next) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var wide = stack.mallocInt(1);
            STBTruetype.stbtt_GetCodepointHMetrics(this.font(), c, wide, null);
            int kern = next < 0 ? 0 : STBTruetype.stbtt_GetCodepointKernAdvance(this.font(), c, next);
            return wide.get(0) + kern;
        }
    }

    float width(String text, int size) {
        return this.line(text).width * this.scale(size);
    }

    Sheet sheet(String text, int size) {
        String letters = COMMON;
        if (size > BIG || !this.line(text).common) {
            int[] own = text.codePoints().sorted().distinct().toArray();
            letters = new String(own, 0, own.length);
        }
        Key key = new Key(this, size, letters);
        Sheet sheet = SHEETS.get(key);
        if (sheet == null) {
            sheet = this.draw(letters, size);
            SHEETS.put(key, sheet);
            if (SHEETS.size() > KEEP) {
                var oldest = SHEETS.entrySet().iterator();
                Textures.release(oldest.next().getValue().texture);
                oldest.remove();
            }
        }
        return sheet;
    }

    private Sheet draw(String letters, int size) {
        float scale = this.scale(size);
        int width = Math.max(512, size * 8);
        Map<Integer, Glyph> glyphs = new HashMap<>();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var x0 = stack.mallocInt(1);
            var y0 = stack.mallocInt(1);
            var x1 = stack.mallocInt(1);
            var y1 = stack.mallocInt(1);
            int x = 1, y = 1, row = 0;
            for (int c : letters.codePoints().toArray()) {
                STBTruetype.stbtt_GetCodepointBitmapBox(this.font(), c, scale, scale, x0, y0, x1, y1);
                int w = x1.get(0) - x0.get(0), h = y1.get(0) - y0.get(0);
                if (x + w + 1 > width) {
                    x = 1;
                    y += row + 1;
                    row = 0;
                }
                glyphs.put(c, new Glyph(x, y, w, h, x0.get(0), y0.get(0)));
                x += w + 1;
                row = Math.max(row, h);
            }
            Pixels pixels = new Pixels(width, y + row + 1);
            glyphs.forEach((c, glyph) -> {
                if (glyph.w <= 0 || glyph.h <= 0) {
                    return;
                }
                ByteBuffer out = MemoryUtil.memCalloc(glyph.w * glyph.h);
                STBTruetype.stbtt_MakeCodepointBitmap(this.font(), out, glyph.w, glyph.h, glyph.w, scale, scale, c);
                for (int i = 0; i < glyph.w * glyph.h; i++) {
                    int at = (glyph.v + i / glyph.w) * width + glyph.u + i % glyph.w;
                    pixels.argb()[at] = (out.get(i) & 255) << 24 | 0xFFFFFF;
                }
                MemoryUtil.memFree(out);
            });
            return new Sheet(Textures.upload(pixels, size > BIG), width, pixels.height(), glyphs);
        }
    }
}
