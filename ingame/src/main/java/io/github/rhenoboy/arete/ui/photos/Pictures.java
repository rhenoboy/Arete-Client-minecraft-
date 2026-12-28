package io.github.rhenoboy.arete.ui.photos;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Reads photos beside the game, in just the size they are shown in, and forgets the ones you looked at longest ago. */
final class Pictures {
    /** The most pixels in memory, about 100 MB. */
    private static final long MOST = 25_000_000;
    /** Without being asked for again a photo is out of sight, and does not have to be read any more. */
    private static final long OUT_OF_SIGHT = 400_000_000L;
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Arete photos");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    /** The longest ago first. */
    private static final Map<Key, Picture> KEPT = new LinkedHashMap<>(16, 0.75f, true);
    private static long pixels;

    /** Fill: cut to fill the size. Otherwise the whole photo fits in it. */
    private record Key(java.nio.file.Path file, long time, int wide, int high, int round, boolean fill) {
    }

    static final class Picture {
        private volatile long asked;
        private boolean waiting = true;
        private boolean broken;
        private Identifier id;
        private int wide;
        private int high;
        private long since;

        /** From 0 to 1 just after it is there. */
        float shown() {
            return this.id == null ? 0 : Math.clamp((System.nanoTime() - this.since) / 160_000_000f, 0, 1);
        }

        boolean isBroken() {
            return this.broken;
        }

        /** Draws it around the middle. */
        void draw(Canvas canvas, float middleX, float middleY) {
            if (this.id != null) {
                float w = this.wide / canvas.unit, h = this.high / canvas.unit;
                canvas.image(this.id, middleX - w / 2, middleY - h / 2, w, h);
            }
        }

        float wide(Canvas canvas) {
            return this.wide / canvas.unit;
        }

        float high(Canvas canvas) {
            return this.high / canvas.unit;
        }
    }

    private Pictures() {
    }

    /** Ask again in every frame that needs it. */
    static Picture get(Canvas canvas, Photo photo, float w, float h, float round, boolean fill) {
        Key key = new Key(photo.file(), photo.time(), canvas.pixels(w), canvas.pixels(h), canvas.pixels(round), fill);
        Picture picture = KEPT.computeIfAbsent(key, none -> new Picture());
        boolean first = picture.asked == 0;
        picture.asked = System.nanoTime();
        if (first || !picture.waiting && picture.id == null && !picture.broken) {
            picture.waiting = true;
            READER.execute(() -> read(key, picture));
        }
        return picture;
    }

    private static void read(Key key, Picture picture) {
        Minecraft mc = Minecraft.getInstance();
        if (System.nanoTime() - picture.asked > OUT_OF_SIGHT) {
            mc.execute(() -> picture.waiting = false);
            return;
        }
        Pixels made = null;
        try {
            made = fit(Pixels.decode(Files.readAllBytes(key.file)), key.wide, key.high, key.fill).rounded(key.round);
        } catch (IOException | OutOfMemoryError e) {
            AreteUi.LOG.warn("Could not read the photo {}", key.file, e);
        }
        Pixels done = made;
        mc.execute(() -> {
            picture.waiting = false;
            picture.broken = done == null;
            if (done != null && KEPT.get(key) == picture) {
                picture.id = Textures.upload(done, false);
                picture.wide = done.width();
                picture.high = done.height();
                picture.since = System.nanoTime();
                pixels += done.argb().length;
                tidy();
            }
        });
    }

    static Pixels fit(Pixels from, int wide, int high, boolean fill) {
        double x = (double) wide / from.width(), y = (double) high / from.height();
        if (!fill) {
            double scale = Math.min(x, y);
            return from.scaled(Math.max(1, (int) Math.round(from.width() * scale)), Math.max(1, (int) Math.round(from.height() * scale)));
        }
        double scale = Math.max(x, y);
        int w = Math.clamp(Math.round(wide / scale), 1, from.width()), h = Math.clamp(Math.round(high / scale), 1, from.height());
        return from.cut((from.width() - w) / 2, (from.height() - h) / 2, w, h).scaled(wide, high);
    }

    private static void tidy() {
        long now = System.nanoTime();
        for (Iterator<Picture> all = KEPT.values().iterator(); all.hasNext() && pixels > MOST;) {
            Picture old = all.next();
            if (!old.waiting && now - old.asked > OUT_OF_SIGHT) {
                drop(old);
                all.remove();
            }
        }
    }

    private static void drop(Picture picture) {
        if (picture.id != null) {
            Textures.release(picture.id);
            pixels -= (long) picture.wide * picture.high;
            picture.id = null;
        }
    }

    /** The library is closed: frees the memory for the game. */
    static void clear() {
        long now = System.nanoTime();
        KEPT.values().removeIf(picture -> {
            // The card on the screen may still show one
            if (now - picture.asked < OUT_OF_SIGHT && picture.wide < 700 || picture.waiting) {
                return false;
            }
            drop(picture);
            return true;
        });
    }
}
