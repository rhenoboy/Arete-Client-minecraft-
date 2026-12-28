package io.github.rhenoboy.arete.ui.photos;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import net.minecraft.client.KeyMapping;

/** The photo that you just made, for a moment on your screen with what you can do with it. */
public final class PhotoCard {
    public static final float WIDTH = 252;
    public static final float HEIGHT = 208;
    private static final float ROUND = 26;
    private static final float EDGE = 8;
    private static final float WIDE = WIDTH - 2 * EDGE;
    private static final float HIGH = 133;
    private static final long SHOWN = 6_000_000_000L;
    private static final long COMES = 380_000_000L;
    private static final long GOES = 260_000_000L;
    private static final long FLASH = 420_000_000L;

    private enum State {
        SAVED, COPYING, COPIED, FAILED
    }

    private static Photo photo;
    private static State state = State.SAVED;
    private static long since;
    private static long until;

    private PhotoCard() {
    }

    static void show(Photo taken) {
        if (taken != null) {
            photo = taken;
            state = State.SAVED;
            since = System.nanoTime();
            until = since + SHOWN;
        }
    }

    static void hide() {
        until = 0;
    }

    static Photo photo() {
        return photo;
    }

    public static boolean showing() {
        return photo != null && until != 0 && System.nanoTime() < until;
    }

    /** Copies the last photo that you made. The card comes back to tell how it went. */
    static void copy() {
        if (photo == null || state == State.COPYING) {
            return;
        }
        Photo copied = photo;
        say(State.COPYING);
        Photos.copy(copied, worked -> {
            if (photo == copied) {
                say(worked ? State.COPIED : State.FAILED);
            }
        });
    }

    private static void say(State now) {
        long time = System.nanoTime();
        state = now;
        // Already there: only the words change
        since = showing() ? since : time;
        until = time + SHOWN;
    }

    public static void draw(Canvas canvas, boolean glass, int ink) {
        if (!showing()) {
            // On its card in the Mods screen and while you move things
            body(canvas, null, State.SAVED, glass, ink, 1, 1);
            return;
        }
        long now = System.nanoTime();
        float in = Look.ease((float) (now - since) / COMES), out = Math.clamp((float) (until - now) / GOES, 0, 1);
        float there = Math.min(in, out);
        try (Canvas moved = canvas.zoomed((1 - there) * 40, 0, 1)) {
            moved.alpha(there);
            body(moved, photo, state, glass, ink, Math.clamp((float) (now - since) / FLASH, 0, 1), (float) (until - now) / SHOWN);
        }
    }

    private static void body(Canvas canvas, Photo of, State state, boolean glass, int ink, float flash, float left) {
        if (glass) {
            canvas.round(0, 0, WIDTH, HEIGHT, ROUND, Look.fade(Look.PAGE, 0.86f));
        }
        float middleX = WIDTH / 2, middleY = EDGE + HIGH / 2;
        if (of == null) {
            int wide = canvas.pixels(WIDE), high = canvas.pixels(HIGH), round = canvas.pixels(ROUND - EDGE);
            var example = Textures.keep("photo/" + wide + "/" + high, () -> example(wide, high, round));
            canvas.image(example, EDGE, EDGE, WIDE, HIGH);
        } else {
            canvas.round(EDGE, EDGE, WIDE, HIGH, ROUND - EDGE, Look.CARD);
            Pictures.get(canvas, of, WIDE, HIGH, ROUND - EDGE, true).draw(canvas, middleX, middleY);
            // The light of the camera
            canvas.round(EDGE, EDGE, WIDE, HIGH, ROUND - EDGE, Look.fade(0xFFFFFFFF, 0.9f * (1 - flash) * (1 - flash)));
        }

        float row = EDGE + HIGH + 21;
        boolean copied = state == State.COPIED;
        String icon = copied ? "check" : state == State.COPYING ? "copy" : state == State.FAILED ? "close" : "camera";
        canvas.icon(icon, EDGE + 16, row, 17, copied ? Look.GOLD : ink);
        write(canvas, Words.get("arete.photo." + state.name().toLowerCase(java.util.Locale.ROOT)), EDGE + 32, row, 15, glass, ink);
        if (of != null) {
            canvas.pill(WIDTH - EDGE - 50, row - 2, 44, 4, Look.fade(ink, 0.18f));
            canvas.pill(WIDTH - EDGE - 50, row - 2, Math.max(4, 44 * Math.clamp(left, 0, 1)), 4, Look.GOLD);
        }
        float x = key(canvas, Photos.OPEN, "arete.photo.view", EDGE + 6, row + 28, glass, ink);
        if (!copied) {
            key(canvas, Photos.COPY, "arete.photo.copy", x + 14, row + 28, glass, ink);
        } else {
            write(canvas, Words.get("arete.photo.paste"), x + 14, row + 28, 13, glass, Look.mix(ink, Look.TEXT_DIM, 0.45f));
        }
    }

    private static Pixels example(int wide, int high, int round) {
        return Pictures.fit(Pixels.ofMod("scene/place.jpg"), wide, high, true).rounded(round);
    }

    /** A round key with what it does. Without a key there is nothing to press. */
    private static float key(Canvas canvas, KeyMapping key, String does, float x, float middle, boolean glass, int ink) {
        if (key.isUnbound()) {
            return x - 14;
        }
        String name = canvas.fit(key.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT), 12, Letters.SEMI, 60);
        float wide = Math.max(24, canvas.textWidth(name, 12, Letters.SEMI) + 14);
        canvas.pill(x, middle - 12, wide, 24, Look.CARD_LIT);
        canvas.text(name, x + wide / 2, middle, 12, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
        String text = Words.get(does);
        write(canvas, text, x + wide + 7, middle, 13, glass, Look.mix(ink, Look.TEXT_DIM, 0.25f));
        return x + wide + 7 + canvas.textWidth(text, 13, Letters.SEMI);
    }

    private static void write(Canvas canvas, String text, float x, float middle, float size, boolean glass, int color) {
        if (!glass) {
            canvas.text(text, x + 1.2f, middle + 1.2f, size, Letters.SEMI, Look.fade(Look.PAGE, 0.75f), Canvas.Align.LEFT);
        }
        canvas.text(text, x, middle, size, Letters.SEMI, color, Canvas.Align.LEFT);
    }
}
