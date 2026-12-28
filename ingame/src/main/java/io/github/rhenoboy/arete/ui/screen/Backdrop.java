package io.github.rhenoboy.arete.ui.screen;

import com.google.gson.Gson;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import io.github.rhenoboy.arete.ui.music.SkyLyrics;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** A place in this Minecraft version where you can stand. It moves a little with the mouse. */
public final class Backdrop {
    private static final float MOVE = 14;
    private static final float ZOOM = 1 + 2.4f * MOVE / 720;
    private static final int LEAVES = 26;
    private static final float EDGE = 40;
    private static CompletableFuture<Place> loading;
    private static Place place;
    private static Identifier picture;
    private static Identifier shadow;
    private static Identifier front;
    private static float x;
    private static float y;
    private static long last;

    /**
     * Numbers in the picture go from 0 to 1. The shadow is a part of its own: left, top, width and height.
     * Words are where the sky has room for lyrics: their middle and how wide they may be.
     * The front, from this pixel on, tells what stands before the sky there.
     */
    private record Scene(float[] feet, float height, float[] shadow, String[] drift, float[] words, int[] front) {
    }

    private record Place(Scene scene, Pixels picture, Pixels shadow, Pixels front, int[] drift) {
        static Place read() {
            try {
                Scene scene = new Gson().fromJson(new String(Pixels.bytesOfMod("scene/place.json"), StandardCharsets.UTF_8), Scene.class);
                int[] drift = new int[scene.drift.length];
                for (int i = 0; i < drift.length; i++) {
                    drift[i] = 0xFF000000 | Integer.parseInt(scene.drift[i].substring(1), 16);
                }
                Pixels picture = Pixels.ofMod("scene/place.jpg"), front = Pixels.ofMod("scene/place.front.png");
                Pixels part = picture.cut(scene.front[0], scene.front[1], front.width(), front.height());
                for (int i = 0; i < part.argb().length; i++) {
                    part.argb()[i] = part.argb()[i] & 0xFFFFFF | (front.argb()[i] & 255) << 24;
                }
                return new Place(scene, picture, Pixels.ofMod("scene/place.png"), part, drift);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private Backdrop() {
    }

    /** Reads the picture beside the loading of the game. */
    public static void prepare() {
        loading = CompletableFuture.supplyAsync(Place::read);
    }

    private static Place place() {
        if (place == null) {
            place = loading.join();
            loading = null;
        }
        return place;
    }

    /** A round corner bit of the picture, made for this many pixels. The middle of it goes from 0 to 1. */
    static Pixels bit(float middleX, float middleY, float part, int wide, int high, float round) {
        Pixels all = place().picture;
        int w = Math.round(all.width() * part), h = Math.min(all.height(), Math.round((float) w * high / wide));
        return all.cut(Math.round((all.width() - w) * middleX), Math.round((all.height() - h) * middleY), w, h)
            .scaled(wide, high).rounded(round);
    }

    static void picture(Canvas canvas) {
        if (picture == null) {
            place();
            picture = Textures.upload(place.picture, true);
            shadow = Textures.upload(place.shadow, true);
        }
        Minecraft mc = Minecraft.getInstance();
        var window = mc.getWindow();
        float toX = 0.5f - (float) (mc.mouseHandler.getScaledXPos(window) / window.getGuiScaledWidth());
        float toY = 0.5f - (float) (mc.mouseHandler.getScaledYPos(window) / window.getGuiScaledHeight());
        long now = System.nanoTime();
        float step = 1 - (float) Math.exp(-(now - last) / 250_000_000.0);
        last = now;
        x += (Math.clamp(toX, -0.5f, 0.5f) - x) * step;
        y += (Math.clamp(toY, -0.5f, 0.5f) - y) * step;
        canvas.cover(picture, place.picture.width(), place.picture.height(), x * MOVE * 2, y * MOVE * 2, ZOOM);
    }

    private static float scale(Canvas canvas) {
        return Math.max(canvas.width / place.picture.width(), canvas.height / place.picture.height()) * ZOOM;
    }

    /** Where a point of the picture is on the screen now. */
    private static float atX(Canvas canvas, float in) {
        return canvas.width / 2 + (in - 0.5f) * place.picture.width() * scale(canvas) + x * MOVE * 2;
    }

    private static float atY(Canvas canvas, float in) {
        return canvas.height / 2 + (in - 0.5f) * place.picture.height() * scale(canvas) + y * MOVE * 2;
    }

    static float feetX(Canvas canvas) {
        return atX(canvas, place.scene.feet[0]);
    }

    static float feetY(Canvas canvas) {
        return atY(canvas, place.scene.feet[1]);
    }

    static float playerHeight(Canvas canvas) {
        return place.scene.height * place.picture.height() * scale(canvas);
    }

    /** The shadow that the sun of this place gives you, from the game itself. */
    static void shadow(Canvas canvas) {
        float[] part = place.scene.shadow;
        canvas.picture(shadow, place.shadow.width(), place.shadow.height(), atX(canvas, part[0]), atY(canvas, part[1]),
            part[2] * place.picture.width() * scale(canvas), part[3] * place.picture.height() * scale(canvas));
    }

    /** The words of the song in the sky of this place, behind its trees. */
    static void lyrics(Canvas canvas) {
        Scene scene = place.scene;
        float wide = scene.words[2] / 2;
        // A narrow window cuts off the sides of the picture
        float left = Math.max(atX(canvas, scene.words[0] - wide), EDGE), right = Math.min(atX(canvas, scene.words[0] + wide), canvas.width - EDGE);
        if (!SkyLyrics.draw(canvas, (left + right) / 2, atY(canvas, scene.words[1]), right - left)) {
            return;
        }
        if (front == null) {
            front = Textures.upload(place.front, true);
        }
        float scale = scale(canvas);
        canvas.picture(front, place.front.width(), place.front.height(), atX(canvas, (float) scene.front[0] / place.picture.width()),
            atY(canvas, (float) scene.front[1] / place.picture.height()), place.front.width() * scale, place.front.height() * scale);
    }

    /** Leaves, or what else falls in this place, on the wind. */
    static void drift(Canvas canvas) {
        double time = System.nanoTime() / 1e9;
        for (int i = 0; i < LEAVES; i++) {
            // Every leaf has its own speed, size and way, always the same ones
            double own = i * 0.61803398875 % 1, other = i * 0.41421356237 % 1;
            double way = (time * (0.018 + 0.02 * own) + other) % 1;
            double at = (own * 1.3 + way * (0.22 + 0.16 * other) + 0.012 * Math.sin(time * (0.7 + own) + i)) % 1.3 - 0.15;
            float size = (float) (3 + 4 * other), flat = (float) (0.35 + 0.65 * Math.abs(Math.sin(time * (0.9 + other) + i * 2)));
            float alpha = (float) (Math.min(1, Math.min(way, 1 - way) * 8) * (0.5 + 0.4 * own));
            canvas.rect((float) at * canvas.width + x * MOVE * (2 + size), (float) (way * 1.1 - 0.05) * canvas.height + y * MOVE * (2 + size),
                size, Math.max(1, size * flat), Look.fade(place.drift[i % place.drift.length], alpha));
        }
    }

    public static void draw(Canvas canvas) {
        picture(canvas);
        // Keeps the title readable on a light picture
        canvas.shade(0, canvas.height * 0.5f, canvas.width, canvas.height * 0.5f, Look.fade(Look.PAGE, 0), Look.fade(Look.PAGE, 0.75f));
    }
}
