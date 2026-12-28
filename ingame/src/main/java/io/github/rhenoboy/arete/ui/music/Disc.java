package io.github.rhenoboy.arete.ui.music;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** The cover of a song as a record that turns, with a line around it that shows how far the song is. */
public final class Disc {
    /** One turn, in nanoseconds. */
    private static final double TURN = 9e9;
    private static final int STEPS_IN_PIXEL = 2;

    private record Made(Pixels from, Identifier id) {
    }

    private record Line(int step, Identifier id) {
    }

    private static final Map<Integer, Made> COVERS = new HashMap<>();
    private static final Map<Integer, Line> LINES = new HashMap<>();
    private static Pixels colorOf;
    private static int color;
    private static double turned;
    private static long last = System.nanoTime();

    private Disc() {
    }

    /** A light color that fits the cover. */
    public static int color(Pixels cover) {
        if (cover == null) {
            return Look.TEXT;
        }
        if (cover != colorOf) {
            colorOf = cover;
            int main = cover.mainColor();
            int most = Math.max(main >> 16 & 255, Math.max(main >> 8 & 255, main & 255));
            float up = 235f / Math.max(1, most);
            int bright = 0xFF000000;
            for (int shift = 0; shift < 24; shift += 8) {
                bright |= Math.min(255, Math.round((main >> shift & 255) * up)) << shift;
            }
            color = Look.mix(bright, 0xFFFFFFFF, 0.25f);
        }
        return color;
    }

    /** Far is from 0 to 1. Less than 0 leaves the line out. */
    static void draw(Canvas canvas, Pixels cover, boolean playing, float far, float middleX, float middleY, float size) {
        long now = System.nanoTime();
        if (playing) {
            turned = (turned + (now - last) / TURN) % 1;
        }
        last = now;
        float inside = size - 9;
        int px = canvas.pixels(inside);
        if (cover == null) {
            canvas.pill(middleX - inside / 2, middleY - inside / 2, inside, inside, Look.CARD_LIT);
            canvas.icon("music", middleX, middleY, inside * 0.46f, Look.TEXT_SOFT);
        } else {
            Made made = COVERS.get(px);
            if (made == null || made.from != cover) {
                if (made != null) {
                    Textures.release(made.id);
                }
                made = new Made(cover, Textures.upload(cover.scaled(px, px).round(), true));
                COVERS.put(px, made);
            }
            canvas.turned(made.id, middleX, middleY, inside, (float) (turned * 2 * Math.PI));
            float hole = size * 0.17f;
            canvas.pill(middleX - hole / 2, middleY - hole / 2, hole, hole, Look.PAGE);
            canvas.pill(middleX - hole / 6, middleY - hole / 6, hole / 3, hole / 3, color(cover));
        }
        int light = color(cover);
        canvas.ring(middleX, middleY, size, 2.5f, Look.fade(light, 0.22f));
        if (far >= 0) {
            canvas.image(line(canvas.pixels(size), canvas.pixels(2.5f), far), middleX - size / 2, middleY - size / 2, size, light);
            double angle = 2 * Math.PI * far;
            float r = size / 2 - 1.25f, dot = 7;
            canvas.pill(middleX + (float) Math.sin(angle) * r - dot / 2, middleY - (float) Math.cos(angle) * r - dot / 2, dot, dot, light);
        }
    }

    /** The part of the ring that is done. Made again only when it is a pixel longer. */
    private static Identifier line(int size, int thick, float far) {
        int steps = Math.max(1, (int) (Math.PI * size / STEPS_IN_PIXEL)), step = Math.round(steps * Math.clamp(far, 0, 1));
        Line made = LINES.get(size);
        if (made == null || made.step != step) {
            if (made != null) {
                Textures.release(made.id);
            }
            Pixels out = new Pixels(size, size);
            float r = size / 2f;
            double end = 2 * Math.PI * step / steps;
            for (int i = 0; i < out.argb().length; i++) {
                float x = i % size + 0.5f - r, y = i / size + 0.5f - r, out0 = (float) Math.hypot(x, y);
                float in = Math.clamp(r - out0 + 0.5f, 0, 1) - Math.clamp(r - thick - out0 + 0.5f, 0, 1);
                double angle = Math.atan2(x, -y);
                if (angle < 0) {
                    angle += 2 * Math.PI;
                }
                in *= (float) Math.clamp((end - angle) * r + 0.5, 0, 1);
                out.argb()[i] = Math.round(255 * Math.max(0, in)) << 24 | 0xFFFFFF;
            }
            made = new Line(step, Textures.upload(out, false));
            LINES.put(size, made);
        }
        return made.id;
    }
}
