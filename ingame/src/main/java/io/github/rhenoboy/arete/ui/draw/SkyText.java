package io.github.rhenoboy.arete.ui.draw;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

/** Letters that stand in the world itself, so what is in front of them covers them. */
public final class SkyText {
    private static final int PIXELS = 160;
    private static final int DOT = 128;
    private static final int LIGHT = 0xF000F0;

    /** A flat sheet in the world: where its middle is, seen from the camera, and which way right is. Up is up. */
    public record Sheet(Vector3f middle, Vector3f right) {
    }

    private record Quad(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
    }

    private SkyText() {
    }

    /** If these letters can be drawn. Songs in some scripts can't. */
    public static boolean has(String text) {
        return Letters.WIDE.has(text);
    }

    /** For letters of size 1. */
    public static float width(String text) {
        return Letters.WIDE.width(text, PIXELS) / PIXELS;
    }

    /** The middle of the text comes at x, its letters stand on y. */
    public static void text(PoseStack pose, SubmitNodeCollector out, Sheet sheet, String text, float x, float y, float size, int color) {
        Letters.Sheet letters = Letters.WIDE.sheet(text, PIXELS);
        float scale = Letters.WIDE.scale(PIXELS), unit = size / PIXELS, left = x - width(text) * size / 2;
        int[] points = Letters.WIDE.points(text), widths = Letters.WIDE.widths(text);
        List<Quad> quads = new ArrayList<>();
        for (int i = 0; i < points.length; i++) {
            Letters.Glyph glyph = letters.glyphs().get(points[i]);
            float x0 = left + glyph.x() * unit, y0 = y - glyph.y() * unit;
            quads.add(new Quad(x0, y0, x0 + glyph.w() * unit, y0 - glyph.h() * unit,
                (float) glyph.u() / letters.width(), (float) glyph.v() / letters.height(),
                (float) (glyph.u() + glyph.w()) / letters.width(), (float) (glyph.v() + glyph.h()) / letters.height()));
            left += widths[i] * scale * unit;
        }
        submit(pose, out, sheet, letters.texture(), quads, color);
    }

    /** A round dot around x, y. */
    public static void dot(PoseStack pose, SubmitNodeCollector out, Sheet sheet, float x, float y, float size, int color) {
        Identifier id = Textures.keep("sky dot", () -> {
            Pixels dot = new Pixels(DOT, DOT);
            for (int i = 0; i < dot.argb().length; i++) {
                dot.argb()[i] = Math.round(255 * Pixels.covered(i % DOT, i / DOT, DOT / 2)) << 24 | 0xFFFFFF;
            }
            return dot;
        }, true);
        submit(pose, out, sheet, id, List.of(new Quad(x - size / 2, y + size / 2, x + size / 2, y - size / 2, 0, 0, 1, 1)), color);
    }

    private static void submit(PoseStack pose, SubmitNodeCollector out, Sheet sheet, Identifier texture, List<Quad> quads, int color) {
        if (color >>> 24 < 8) {
            return;
        }
        out.submitCustomGeometry(pose, RenderTypes.text(texture), (at, buffer) -> {
            for (Quad quad : quads) {
                corner(at, buffer, sheet, quad.x0, quad.y0, quad.u0, quad.v0, color);
                corner(at, buffer, sheet, quad.x0, quad.y1, quad.u0, quad.v1, color);
                corner(at, buffer, sheet, quad.x1, quad.y1, quad.u1, quad.v1, color);
                corner(at, buffer, sheet, quad.x1, quad.y0, quad.u1, quad.v0, color);
            }
        });
    }

    private static void corner(PoseStack.Pose at, VertexConsumer buffer, Sheet sheet, float x, float y, float u, float v, int color) {
        buffer.addVertex(at, sheet.middle.x + sheet.right.x * x, sheet.middle.y + y, sheet.middle.z + sheet.right.z * x)
            .setColor(color).setUv(u, v).setLight(LIGHT);
    }
}
