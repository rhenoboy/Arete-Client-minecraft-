package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** The picture of this Minecraft version, the same one as in the launcher. It moves a little with the mouse. */
public final class Backdrop {
    private static final float MOVE = 14;
    private static CompletableFuture<Pixels> loading;
    private static Identifier texture;
    private static int width;
    private static int height;
    private static float x;
    private static float y;
    private static long last;

    private Backdrop() {
    }

    /** Reads the picture beside the loading of the game. */
    public static void prepare() {
        loading = CompletableFuture.supplyAsync(() -> Pixels.ofMod("home.jpg"));
    }

    static void draw(Canvas canvas, float zoom) {
        if (texture == null) {
            Pixels pixels = loading.join();
            loading = null;
            width = pixels.width();
            height = pixels.height();
            texture = Textures.upload(pixels, true);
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
        canvas.cover(texture, width, height, x * MOVE * 2, y * MOVE * 2, zoom * (1 + 2.4f * MOVE / 720));
    }

    public static void draw(Canvas canvas) {
        draw(canvas, 1);
        // Keeps the title readable on a light picture
        canvas.shade(0, canvas.height * 0.5f, canvas.width, canvas.height * 0.5f, Look.fade(Look.PAGE, 0), Look.fade(Look.PAGE, 0.75f));
    }
}
