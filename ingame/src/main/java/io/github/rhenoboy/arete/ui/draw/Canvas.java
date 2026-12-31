package io.github.rhenoboy.arete.ui.draw;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/**
 * Draws round shapes, letters and pictures on the pixels of the screen itself instead of Minecraft's big GUI pixels.
 * Sizes are in points: a screen of 1280 by 720 has that many points, a bigger one has the same number in more pixels.
 */
public final class Canvas implements AutoCloseable {
    public enum Align {
        LEFT, CENTER, RIGHT
    }

    private static final Map<Integer, Identifier> DISCS = new HashMap<>();
    private static final Map<Integer, Identifier> HOLES = new HashMap<>();

    public final GuiGraphicsExtractor graphics;
    /** Pixels in a point. */
    public final float unit;
    public final float width;
    public final float height;
    private float alpha = 1;

    private Canvas(GuiGraphicsExtractor graphics, float unit) {
        var window = Minecraft.getInstance().getWindow();
        this.graphics = graphics;
        this.unit = unit;
        this.width = window.getWidth() / unit;
        this.height = window.getHeight() / unit;
        float pixel = 1f / window.getGuiScale();
        graphics.pose().pushMatrix();
        graphics.pose().scale(pixel, pixel);
    }

    private Canvas(Canvas from, float x, float y, float zoom) {
        this.graphics = from.graphics;
        this.unit = from.unit * zoom;
        this.width = from.width / zoom;
        this.height = from.height / zoom;
        this.alpha = from.alpha;
        this.graphics.pose().pushMatrix();
        this.graphics.pose().translate(from.px(x), from.px(y));
    }

    /** A canvas on this one that starts at x, y and draws everything bigger or smaller. */
    public Canvas zoomed(float x, float y, float zoom) {
        return new Canvas(this, x, y, zoom);
    }

    public static Canvas open(GuiGraphicsExtractor graphics) {
        return new Canvas(graphics, unitNow());
    }

    /** For a shape that Minecraft measures itself: one point is one GUI pixel. */
    public static Canvas openGui(GuiGraphicsExtractor graphics) {
        return new Canvas(graphics, Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** Pixels in a point. Follows the size of the window, and gets smaller with a smaller GUI scale. */
    public static float unitNow() {
        var window = Minecraft.getInstance().getWindow();
        float fit = Math.min(window.getWidth() / 1280f, window.getHeight() / 720f);
        float chosen = (float) window.getGuiScale() / Math.max(1, window.calculateScale(0, false));
        return Math.max(0.4f, fit * Math.clamp(chosen, 0.6f, 1));
    }

    /** GUI pixels in a point. */
    public static float guiUnit() {
        return unitNow() / Minecraft.getInstance().getWindow().getGuiScale();
    }

    @Override
    public void close() {
        this.graphics.pose().popMatrix();
    }

    /** Nothing outside this shows, until {@link #unclip()}. */
    public void clip(float x, float y, float w, float h) {
        this.graphics.enableScissor(this.px(x), this.px(y), this.px(x + w), this.px(y + h));
    }

    public void unclip() {
        this.graphics.disableScissor();
    }

    /** Everything drawn from now on is this see-through. */
    public void alpha(float alpha) {
        this.alpha = Math.clamp(alpha, 0, 1);
    }

    private int px(float points) {
        return Math.round(points * this.unit);
    }

    private void blit(Identifier id, int x, int y, int w, int h, int u, int v, int uw, int vh, int tw, int th, int color) {
        int faded = Look.fade(color, this.alpha);
        if (w > 0 && h > 0 && faded >>> 24 != 0) {
            this.graphics.blit(GuiPipeline.TEXTURED, id, x, y, u, v, w, h, uw, vh, tw, th, faded);
        }
    }

    private void fill(int x, int y, int w, int h, int color) {
        int faded = Look.fade(color, this.alpha);
        if (w > 0 && h > 0 && faded >>> 24 != 0) {
            this.graphics.fill(x, y, x + w, y + h, faded);
        }
    }

    public void rect(float x, float y, float w, float h, int color) {
        this.fill(this.px(x), this.px(y), this.px(x + w) - this.px(x), this.px(y + h) - this.px(y), color);
    }

    /** From one color at the top to another one at the bottom. */
    public void shade(float x, float y, float w, float h, int top, int bottom) {
        this.graphics.fillGradient(this.px(x), this.px(y), this.px(x + w), this.px(y + h),
            Look.fade(top, this.alpha), Look.fade(bottom, this.alpha));
    }

    /** From this color at the left to nothing at the right. */
    public void sideShade(float x, float y, float w, float h, int color) {
        Identifier ramp = Textures.keep("ramp", () -> {
            Pixels out = new Pixels(256, 1);
            for (int i = 0; i < 256; i++) {
                float left = 1 - i / 255f;
                out.argb()[i] = Math.round(255 * left * left * (3 - 2 * left)) << 24 | 0xFFFFFF;
            }
            return out;
        });
        this.blit(ramp, this.px(x), this.px(y), this.px(w), this.px(h), 0, 0, 256, 1, 256, 1, color);
    }

    /** A picture in any size. */
    public void picture(Identifier id, int w, int h, float x, float y, float wide, float high) {
        this.blit(id, this.px(x), this.px(y), this.px(x + wide) - this.px(x), this.px(y + high) - this.px(y), 0, 0, w, h, w, h, -1);
    }

    /** A white square picture in any size and color. */
    public void tinted(Identifier id, int size, float x, float y, float wide, float high, int color) {
        this.blit(id, this.px(x), this.px(y), this.pixels(wide), this.pixels(high), 0, 0, size, size, size, size, color);
    }

    /** The same around a middle, turned this many radians. */
    public void spun(Identifier id, int size, float middleX, float middleY, float wide, float turn, int color) {
        var pose = this.graphics.pose();
        int across = this.pixels(wide);
        pose.pushMatrix();
        pose.translate(this.px(middleX), this.px(middleY));
        pose.rotate(turn);
        this.blit(id, -across / 2, -across / 2, across, across, 0, 0, size, size, size, size, color);
        pose.popMatrix();
    }

    /** One of Minecraft's items. Only in a world: before that the game doesn't know its items yet. */
    public void item(net.minecraft.world.item.ItemStack stack, float middleX, float middleY, float size) {
        var pose = this.graphics.pose();
        float zoom = size * this.unit / 16;
        pose.pushMatrix();
        pose.translate(this.px(middleX - size / 2), this.px(middleY - size / 2));
        pose.scale(zoom, zoom);
        this.graphics.fakeItem(stack, 0, 0);
        pose.popMatrix();
    }

    private static Identifier disc(int r) {
        return DISCS.computeIfAbsent(r, size -> Textures.upload(disc(size, false), false));
    }

    private static Identifier hole(int r) {
        return HOLES.computeIfAbsent(r, size -> Textures.upload(disc(size, true), false));
    }

    private static Pixels disc(int r, boolean outside) {
        Pixels out = new Pixels(2 * r, 2 * r);
        for (int i = 0; i < out.argb().length; i++) {
            float in = Pixels.covered(i % (2 * r), i / (2 * r), r);
            out.argb()[i] = Math.round(255 * (outside ? 1 - in : in)) << 24 | 0xFFFFFF;
        }
        return out;
    }

    public void round(float x, float y, float w, float h, float r, int color) {
        int x0 = this.px(x), y0 = this.px(y), wide = this.px(x + w) - x0, high = this.px(y + h) - y0;
        int c = Math.min(this.px(r), Math.min(wide, high) / 2);
        if (c <= 0) {
            this.fill(x0, y0, wide, high, color);
            return;
        }
        Identifier disc = disc(c);
        int size = 2 * c;
        this.blit(disc, x0, y0, c, c, 0, 0, c, c, size, size, color);
        this.blit(disc, x0 + wide - c, y0, c, c, c, 0, c, c, size, size, color);
        this.blit(disc, x0, y0 + high - c, c, c, 0, c, c, c, size, size, color);
        this.blit(disc, x0 + wide - c, y0 + high - c, c, c, c, c, c, c, size, size, color);
        this.fill(x0 + c, y0, wide - size, high, color);
        this.fill(x0, y0 + c, c, high - size, color);
        this.fill(x0 + wide - c, y0 + c, c, high - size, color);
    }

    public void pill(float x, float y, float w, float h, int color) {
        this.round(x, y, w, h, Math.min(w, h) / 2, color);
    }

    /** A picture that was made for exactly this size, see {@link #pixels(float)}. */
    public void image(Identifier id, float x, float y, float w, float h) {
        int wide = this.pixels(w), high = this.pixels(h);
        this.blit(id, this.px(x), this.px(y), wide, high, 0, 0, wide, high, wide, high, -1);
    }

    /** A round picture that was made for exactly this size, see {@link #pixels(float)}. */
    public void image(Identifier id, float x, float y, float size) {
        int wide = this.pixels(size);
        this.blit(id, this.px(x), this.px(y), wide, wide, 0, 0, wide, wide, wide, wide, -1);
    }

    /** The face of a player skin with its hat, round on the dark edge. */
    public void face(Identifier skin, float x, float y, float size) {
        this.face(skin, x, y, size, Look.PAGE);
    }

    /** The face of a player skin, round on something of the color `behind`. */
    public void face(Identifier skin, float x, float y, float size, int behind) {
        int px = this.pixels(size), x0 = this.px(x), y0 = this.px(y);
        this.blit(skin, x0, y0, px, px, 8, 8, 8, 8, 64, 64, -1);
        this.blit(skin, x0, y0, px, px, 40, 8, 8, 8, 64, 64, -1);
        Identifier outside = hole((px + 1) / 2);
        int full = (px + 1) / 2 * 2;
        this.blit(outside, x0, y0, full, full, 0, 0, full, full, full, full, behind);
    }

    /** The face of a player skin, round on anything. Cut in strips, so only for a small one. */
    public void faceOnGlass(Identifier skin, float x, float y, float size) {
        int px = this.pixels(size), x0 = this.px(x), y0 = this.px(y);
        for (int from = 0, to; from < px; from = to) {
            int in = outside(from, px);
            for (to = from + 1; to < px && outside(to, px) == in; to++) {
            }
            // The skin counted in pixels of the screen: a face of 8 is px wide
            this.blit(skin, x0 + in, y0 + from, px - 2 * in, to - from, px + in, px + from, px - 2 * in, to - from, 8 * px, 8 * px, -1);
            this.blit(skin, x0 + in, y0 + from, px - 2 * in, to - from, 5 * px + in, px + from, px - 2 * in, to - from, 8 * px, 8 * px, -1);
        }
    }

    /** How many pixels at the left of this row lie outside a circle. */
    private static int outside(int row, int size) {
        float r = size / 2f, down = row + 0.5f - r;
        return Math.round(r - (float) Math.sqrt(r * r - down * down));
    }

    /** A round line. */
    public void ring(float middleX, float middleY, float size, float line, int color) {
        int r = this.px(size / 2), thick = Math.max(1, this.px(line));
        Identifier id = Textures.keep("ring" + r + "/" + thick, () -> {
            Pixels out = new Pixels(2 * r, 2 * r);
            for (int i = 0; i < out.argb().length; i++) {
                int px = i % (2 * r), py = i / (2 * r);
                float in = Pixels.covered(px, py, r) - Pixels.covered(px - thick, py - thick, r - thick);
                out.argb()[i] = Math.round(255 * Math.clamp(in, 0, 1)) << 24 | 0xFFFFFF;
            }
            return out;
        });
        this.blit(id, this.px(middleX) - r, this.px(middleY) - r, 2 * r, 2 * r, 0, 0, 2 * r, 2 * r, 2 * r, 2 * r, color);
    }

    public int pixels(float points) {
        return Math.max(1, this.px(points));
    }

    /** Fills the screen with a picture without stretching it. Shift and zoom move it a little. */
    public void cover(Identifier id, int w, int h, float shiftX, float shiftY, float zoom) {
        float wide = this.width * this.unit, high = this.height * this.unit;
        float scale = Math.max(wide / w, high / h) * zoom;
        var pose = this.graphics.pose();
        pose.pushMatrix();
        pose.translate((wide - w * scale) / 2 + shiftX * this.unit, (high - h * scale) / 2 + shiftY * this.unit);
        pose.scale(scale, scale);
        this.blit(id, 0, 0, w, h, 0, 0, w, h, w, h, -1);
        pose.popMatrix();
    }

    /** Covers what lies outside a round window. Corners: 1 top left, 2 top right, 4 bottom left, 8 bottom right. */
    public void window(float x, float y, float w, float h, float r, int corners, int color) {
        int x0 = this.px(x), y0 = this.px(y), x1 = this.px(x + w), y1 = this.px(y + h);
        int right = (int) Math.ceil(this.width * this.unit), bottom = (int) Math.ceil(this.height * this.unit);
        this.fill(0, 0, right, y0, color);
        this.fill(0, y1, right, bottom - y1, color);
        this.fill(0, y0, x0, y1 - y0, color);
        this.fill(x1, y0, right - x1, y1 - y0, color);
        if ((corners & 1) != 0) this.inner(x, y, r, 0, color);
        if ((corners & 2) != 0) this.inner(x + w, y, r, 1, color);
        if ((corners & 4) != 0) this.inner(x, y + h, r, 2, color);
        if ((corners & 8) != 0) this.inner(x + w, y + h, r, 3, color);
    }

    /** Fills the bit between a sharp corner and a round one. The corner lies at x, y. */
    private void inner(float x, float y, float r, int corner, int color) {
        int c = this.px(r);
        if (c > 0) {
            int left = corner % 2 * c, top = corner / 2 * c;
            this.blit(hole(c), this.px(x) - left, this.px(y) - top, c, c, left, top, c, c, 2 * c, 2 * c, color);
        }
    }

    /**
     * The launcher's own shape: a picture with a dark edge and round steps cut out of two corners. The first step is at the
     * top left, the second one at the bottom right. A step of width 0 is left out.
     */
    public void steps(float w1, float h1, float w2, float h2) {
        float edge = Look.EDGE, r = Look.ROUND;
        float right = this.width - edge, bottom = this.height - edge;
        this.window(edge, edge, right - edge, bottom - edge, r, 6 | (w1 > 0 ? 0 : 1) | (w2 > 0 ? 0 : 8), Look.PAGE);
        if (w1 > 0) {
            this.rect(edge, edge, w1 - r - edge, h1 - edge, Look.PAGE);
            this.rect(w1 - r, edge, r, h1 - r - edge, Look.PAGE);
            this.quarter(w1 - r, h1 - r, r, 3);
            this.inner(w1, edge, r, 0, Look.PAGE);
            this.inner(edge, h1, r, 0, Look.PAGE);
        }
        if (w2 > 0) {
            float x = this.width - w2, y = this.height - h2;
            this.rect(x + r, y, right - x - r, bottom - y, Look.PAGE);
            this.rect(x, y + r, r, bottom - y - r, Look.PAGE);
            this.quarter(x, y, r, 0);
            this.inner(x, bottom, r, 3, Look.PAGE);
            this.inner(right, y, r, 3, Look.PAGE);
        }
    }

    /** A card with a round step for a button cut out of the bottom right corner. */
    public void card(float x, float y, float w, float h, float r, float step, int color) {
        float cut = Math.min(r, step / 2), right = x + w, bottom = y + h;
        this.round(x, y, w - step, h, r, color);
        this.round(x, y, w, h - step, r, color);
        // The two bars are round where they meet the step, fill what is missing there and in the inside corner
        this.rect(right - step - r, y + r, r, h - step - r, color);
        this.hollow(right - step, bottom - step, cut, color);
    }

    /** A panel with a round step for a button cut out of the top right corner. */
    public void panel(float x, float y, float w, float h, float r, float step, int color) {
        this.round(x, y, w - step, h, r, color);
        this.round(x, y + step, w, h - step, r, color);
        this.rect(x + w - step - r, y + step, r, h - step - r, color);
        int c = this.px(Math.min(r, step / 2));
        this.blit(hole(c), this.px(x + w - step), this.px(y + step) - c, c, c, 0, c, c, c, 2 * c, 2 * c, color);
    }

    /** Soft light from the middle that is gone at the edges. */
    public void glow(float x, float y, float w, float h, int color) {
        Identifier id = Textures.keep("glow", () -> {
            Pixels out = new Pixels(128, 128);
            for (int i = 0; i < out.argb().length; i++) {
                float far = (float) Math.min(1, Math.hypot(i % 128 - 63.5, i / 128 - 63.5) / 64);
                out.argb()[i] = Math.round(255 * (1 - far) * (1 - far) * (1 + 2 * far)) << 24 | 0xFFFFFF;
            }
            return out;
        }, true);
        this.blit(id, this.px(x), this.px(y), this.px(w), this.px(h), 0, 0, 128, 128, 128, 128, color);
    }

    private void hollow(float x, float y, float r, int color) {
        int c = this.px(r);
        this.blit(hole(c), this.px(x), this.px(y), c, c, 0, 0, c, c, 2 * c, 2 * c, color);
    }

    private void quarter(float x, float y, float r, int corner) {
        int c = this.px(r);
        this.blit(disc(c), this.px(x), this.px(y), this.px(x + r) - this.px(x), this.px(y + r) - this.px(y),
            corner % 2 * c, corner / 2 * c, c, c, 2 * c, 2 * c, Look.PAGE);
    }

    public void icon(String name, float middleX, float middleY, float size, int color) {
        this.icon(name, middleX, middleY, size, color, 0);
    }

    /** An icon with the top part left out, from 0 for all of it to 1 for nothing. */
    public void icon(String name, float middleX, float middleY, float size, int color, float without) {
        int px = this.pixels(size);
        Identifier id = Textures.keep(name + px, () -> Pixels.ofMod("icon/" + name + ".png").scaled(px, px));
        int skip = Math.round(px * without);
        this.blit(id, this.px(middleX) - px / 2, this.px(middleY) - px / 2 + skip, px, px - skip,
            0, skip, px, px - skip, px, px, color);
    }

    /** The middle of the capital letters comes at middleY. */
    public void text(String text, float x, float middleY, float size, Letters face, int color, Align align) {
        text = clean(text);
        int px = Math.max(6, this.px(size));
        float left = x * this.unit;
        if (align != Align.LEFT) {
            float width = this.textWidth(text, size, face) * this.unit;
            left -= align == Align.CENTER ? width / 2 : width;
        }
        if (!face.has(text)) {
            this.minecraftText(text, left, middleY, px, color);
            return;
        }
        Letters.Sheet sheet = face.sheet(text, px);
        float scale = face.scale(px);
        int base = Math.round(middleY * this.unit + px * 0.355f);
        int[] points = face.points(text), widths = face.widths(text);
        for (int i = 0; i < points.length; i++) {
            Letters.Glyph glyph = sheet.glyphs().get(points[i]);
            this.blit(sheet.texture(), Math.round(left) + glyph.x(), base + glyph.y(), glyph.w(), glyph.h(),
                glyph.u(), glyph.v(), glyph.w(), glyph.h(), sheet.width(), sheet.height(), color);
            left += widths[i] * scale;
        }
    }

    private void minecraftText(String text, float left, float middleY, int px, int color) {
        int faded = Look.fade(color, this.alpha);
        int scale = Math.max(1, Math.round(px / 10f));
        var pose = this.graphics.pose();
        pose.pushMatrix();
        pose.translate(Math.round(left), Math.round(middleY * this.unit - 3.5f * scale));
        pose.scale(scale, scale);
        this.graphics.text(Minecraft.getInstance().font, text, 0, 0, faded, false);
        pose.popMatrix();
    }

    public float textWidth(String text, float size, Letters face) {
        return textWidth(text, size, face, this.unit);
    }

    public static float textWidth(String text, float size, Letters face, float unit) {
        text = clean(text);
        int px = Math.max(6, Math.round(size * unit));
        float width = face.has(text)
            ? face.width(text, px)
            : Minecraft.getInstance().font.width(text) * Math.max(1, Math.round(px / 10f));
        return width / unit;
    }

    /** Shortens a text until it fits. */
    public String fit(String text, float size, Letters face, float width) {
        text = clean(text);
        if (this.textWidth(text, size, face) <= width) {
            return text;
        }
        while (!text.isEmpty() && this.textWidth(text + "\u2026", size, face) > width) {
            text = text.substring(0, text.offsetByCodePoints(text.length(), -1)).stripTrailing();
        }
        return text + "\u2026";
    }

    /** Cuts a text into lines. What does not fit in the last line ends with dots. */
    public List<String> lines(String text, float size, Letters face, float width, int most) {
        List<String> lines = new ArrayList<>();
        String line = "";
        String[] words = clean(text).strip().split("\\s+");
        for (int i = 0; i < words.length; i++) {
            String longer = line.isEmpty() ? words[i] : line + " " + words[i];
            if (line.isEmpty() || this.textWidth(longer, size, face) <= width) {
                line = longer;
                continue;
            }
            if (lines.size() == most - 1) {
                line = longer + " \u2026";
                break;
            }
            lines.add(line);
            line = words[i];
        }
        lines.add(line);
        lines.replaceAll(each -> this.fit(each, size, face, width));
        return lines;
    }

    private static String clean(String text) {
        if (text.indexOf('\u00A7') < 0 && text.indexOf('\n') < 0) {
            return text;
        }
        String plain = ChatFormatting.stripFormatting(text);
        return plain == null ? "" : plain.replace('\n', ' ');
    }
}
