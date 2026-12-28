package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;

/** Your own crosshair in the place of Minecraft's. */
public final class Crosshair {
    public enum Shape {
        CROSS, T, CIRCLE, DOT
    }

    private Crosshair() {
    }

    public static Shape shape() {
        return Shape.values()[Math.clamp(Pvp.get().cross.shape, 0, Shape.values().length - 1)];
    }

    /** Counts in whole pixels, so both sides are always the same. */
    public static void draw(Canvas canvas, float x, float y, float zoom) {
        Pvp.Cross mine = Pvp.get().cross;
        Shape shape = shape();
        float px = 1 / canvas.unit;
        int thick = canvas.pixels(mine.thick * zoom), length = canvas.pixels(mine.length * zoom), gap = Math.round(mine.gap * zoom * canvas.unit);
        // The middle of the screen lies on a pixel or between two
        float left = Math.round(x * canvas.unit - thick / 2f), top = Math.round(y * canvas.unit - thick / 2f);
        int edge = mine.edge ? canvas.pixels(1.2f * zoom) : 0;
        int ink = Pvp.INKS[Math.clamp(mine.ink, 0, Pvp.INKS.length - 1)];
        for (int grow = edge; ; grow = 0) {
            int color = grow > 0 ? Look.fade(Look.PAGE, 0.8f) : ink;
            if (shape == Shape.CROSS || shape == Shape.T) {
                bar(canvas, left - gap - length, top, length, thick, grow, color);
                bar(canvas, left + thick + gap, top, length, thick, grow, color);
                bar(canvas, left, top + thick + gap, thick, length, grow, color);
                if (shape == Shape.CROSS) {
                    bar(canvas, left, top - gap - length, thick, length, grow, color);
                }
            }
            if (shape == Shape.CIRCLE) {
                float size = 2 * (gap + length) + thick;
                canvas.ring((left + thick / 2f) * px, (top + thick / 2f) * px, (size + 2 * grow) * px, (thick + 2 * grow) * px, color);
            }
            if (shape == Shape.DOT || mine.dot) {
                int size = shape == Shape.DOT ? thick + length / 2 * 2 : thick;
                bar(canvas, left - (size - thick) / 2, top - (size - thick) / 2, size, size, grow, color);
            }
            if (grow == 0) {
                return;
            }
        }
    }

    private static void bar(Canvas canvas, float x, float y, int w, int h, int grow, int color) {
        float px = 1 / canvas.unit;
        float wide = (w + 2 * grow) * px, high = (h + 2 * grow) * px;
        canvas.round((x - grow) * px, (y - grow) * px, wide, high, Pvp.get().cross.round ? Math.min(wide, high) / 2 : 0, color);
    }
}
