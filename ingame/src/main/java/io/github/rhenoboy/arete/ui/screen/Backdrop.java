package io.github.rhenoboy.arete.ui.screen;

import com.google.gson.Gson;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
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
    private static CompletableFuture<Place> loading;
    private static Place place;
    private static Identifier picture;
    private static Identifier shadow;
    private static float x;
    private static float y;
    private static long last;

    /** Numbers in the picture go from 0 to 1. The shadow is a part of its own: left, top, width and height. */
    private record Scene(float[] feet, float height, float[] shadow, String[] drift) {
    }

    private record Place(Scene scene, Pixels picture, Pixels shadow, int[] drift) {
        static Place read() {
            try {
                Scene scene = new Gson().fromJson(new String(Pixels.bytesOfMod("scene/place.json"), StandardCharsets.UTF_8), Scene.class);
                int[] drift = new int[scene.drift.length];
                for (int i = 0; i < drift.length; i++) {
                    drift[i] = 0xFF000000 | Integer.parseInt(scene.drift[i].substring(1), 16);
                }
                return new Place(scene, Pixels.ofMod("scene/place.jpg"), Pixels.ofMod("scene/place.png"), drift);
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

    public static void picture(Canvas canvas) {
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

    /** The shadow that the sun of this place gives you, from the game itself. Others stand a bit further. */
    static void shadow(Canvas canvas, float right, float down) {
        float[] part = place.scene.shadow;
        canvas.picture(shadow, place.shadow.width(), place.shadow.height(), atX(canvas, part[0]) + right, atY(canvas, part[1]) + down,
            part[2] * place.picture.width() * scale(canvas), part[3] * place.picture.height() * scale(canvas));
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
