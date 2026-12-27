package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;

/** The loading screen: the logo fills up with gold. When it is full, a round window opens to the game. */
public final class Opening {
    public static final long OPEN_MILLIS = 900;

    private Opening() {
    }

    /** Open goes from 0, all dark, to 1, all gone. */
    public static void draw(Canvas canvas, float progress, float open) {
        float r = Look.ROUND;
        if (open <= 0) {
            canvas.rect(0, 0, canvas.width + 1, canvas.height + 1, Look.PAGE);
        } else {
            float grown = Look.ease(open);
            // At the end the round corners are just outside the screen
            float w = 2 * r + canvas.width * grown, h = 2 * r + canvas.height * grown;
            canvas.window((canvas.width - w) / 2, (canvas.height - h) / 2, w, h, r, 15, Look.PAGE);
        }
        float x = canvas.width / 2, y = canvas.height / 2 - 16;
        canvas.alpha(1 - open * 5);
        canvas.icon("logo", x, y, 132, Look.CARD_HOVER);
        canvas.icon("logo", x, y, 132, Look.GOLD, 1 - progress);
        canvas.text("arete", x, y + 104, 30, Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
        canvas.alpha(1);
    }
}
