package io.github.rhenoboy.arete.ui.music;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Pixels;

/** The song on your screen while you play. */
public final class MusicPart {
    public static final float WIDTH = 264;
    public static final float HEIGHT = 64;
    /** For a card and while moving things, when nothing plays. */
    private static final Music.Song EXAMPLE = new Music.Song("Your song", "Who made it", null, null, false, 40, 100, true, true, 0);

    private MusicPart() {
    }

    public static void draw(Canvas canvas, float x, float y, boolean glass, int ink) {
        Music.Song song = Music.song() == null ? EXAMPLE : Music.song();
        int light = Disc.color(song.cover());
        if (glass) {
            canvas.pill(x, y, WIDTH, HEIGHT, Look.GLASS);
            canvas.pill(x, y, WIDTH, HEIGHT, Look.fade(light, 0.10f));
        }
        float middle = y + HEIGHT / 2;
        Disc.draw(canvas, song.cover(), song.playing(), far(song), x + HEIGHT / 2, middle, HEIGHT - 10);
        float left = x + HEIGHT + 6, room = WIDTH - HEIGHT - 6 - 46;
        write(canvas, canvas.fit(song.title(), 15, Letters.SEMI, room), left, middle - 9, 15, glass, ink);
        write(canvas, canvas.fit(song.artist(), 12.5f, Letters.SEMI, room), left, middle + 11, 12.5f, glass, Look.mix(ink, Look.TEXT_DIM, 0.45f));
        bars(canvas, song, x + WIDTH - 34, middle, light);
        String sung = SkyLyrics.elsewhere(song);
        if (sung != null) {
            sung(canvas, sung, x, y + HEIGHT + 6, glass, ink);
        }
    }

    /** In a cave there is no sky for the words, so they come below the song. */
    private static void sung(Canvas canvas, String text, float x, float y, boolean glass, int ink) {
        var lines = canvas.lines(text, 14, Letters.SEMI, WIDTH - 36, 2);
        if (glass) {
            canvas.round(x, y, WIDTH, 14 + 18 * lines.size(), 16, Look.GLASS);
        }
        for (int i = 0; i < lines.size(); i++) {
            write(canvas, lines.get(i), x + 18, y + 16 + 18 * i, 14, glass, ink);
        }
    }

    static float far(Music.Song song) {
        return song.length() <= 0 ? -1 : (float) song.now() / song.length();
    }

    /** Three round bars that jump while the song plays, and lie still as dots when it does not. */
    private static void bars(Canvas canvas, Music.Song song, float x, float middle, int color) {
        double time = System.nanoTime() / 1e9;
        for (int i = 0; i < 3; i++) {
            float high = !song.playing() ? 4 : 9 + 7 * (float) Math.sin(time * (5.1 + 1.7 * i) + 2 * i);
            canvas.pill(x + 6 * i, middle - high / 2, 4, high, Look.fade(color, song.playing() ? 1 : 0.6f));
        }
    }

    private static void write(Canvas canvas, String text, float x, float middle, float size, boolean glass, int color) {
        if (!glass) {
            canvas.text(text, x + 1.2f, middle + 1.2f, size, Letters.SEMI, Look.fade(Look.PAGE, 0.75f), Canvas.Align.LEFT);
        }
        canvas.text(text, x, middle, size, Letters.SEMI, color, Canvas.Align.LEFT);
    }

    /** `2:07` */
    static String time(long millis) {
        long seconds = millis / 1000;
        return seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    /** The song in the pause menu, bigger and with buttons on it. */
    public static final class Card {
        public static final float WIDTH = 372;
        public static final float HEIGHT = 128;
        static final float BUTTON = 40;

        private Card() {
        }

        /** Where the first of the three buttons starts, seen from the card. */
        public static float buttonX(int number) {
            return HEIGHT + 4 + number * (BUTTON + 8);
        }

        public static float buttonY() {
            return HEIGHT - BUTTON - 16;
        }

        public static void draw(Canvas canvas, Music.Song song, float x, float y) {
            Pixels cover = song.cover();
            canvas.round(x, y, WIDTH, HEIGHT, HEIGHT / 2, Look.fade(Look.PAGE, 0.86f));
            canvas.round(x, y, WIDTH, HEIGHT, HEIGHT / 2, Look.fade(Disc.color(cover), 0.10f));
            Disc.draw(canvas, cover, song.playing(), far(song), x + HEIGHT / 2, y + HEIGHT / 2, HEIGHT - 20);
            float left = x + HEIGHT + 4, room = WIDTH - HEIGHT - 4 - 40;
            canvas.text(canvas.fit(song.title(), 19, Letters.WIDE, room), left, y + 28, 19, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(canvas.fit(song.artist(), 14, Letters.SEMI, room), left, y + 52, 14, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
            if (song.length() > 0) {
                canvas.text(time(song.now()), x + WIDTH - 40, y + buttonY() + 12, 14, Letters.SEMI, Look.TEXT, Canvas.Align.RIGHT);
                canvas.text(time(song.length()), x + WIDTH - 40, y + buttonY() + 30, 12, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.RIGHT);
            }
        }
    }
}
