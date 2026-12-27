package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** On the way to a world or server: your face travels to its icon. */
public final class Travel {
    private static final float TRACK = 460;
    private static final float BUBBLE = 76;
    private static Recent to;
    private static WeakReference<Object> from = new WeakReference<>(null);
    private static float shown;
    private static long last;

    private Travel() {
    }

    /** Called when the player joins a server. */
    public static void to(ServerData server) {
        leave();
        if (server == null) {
            return;
        }
        AreteUi.SETTINGS.servers.put(server.ip, System.currentTimeMillis());
        AreteUi.SETTINGS.save();
        to = Recent.ofServer(server);
    }

    private static void leave() {
        if (to != null) {
            to.close();
        }
        to = null;
        from.clear();
    }

    private static Recent goal() {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (server != null && from.get() != server) {
            leave();
            from = new WeakReference<>(server);
            to = Recent.ofWorld(server.getWorldData().getLevelName(), server.getWorldScreenshotFile().orElse(null));
        }
        return to;
    }

    /** How far each step of joining a server is. */
    public static float progress(Component status) {
        String key = status.getContents() instanceof TranslatableContents text ? text.getKey() : "";
        return switch (key) {
            case "connect.connecting" -> 0.15f;
            case "connect.authorizing" -> 0.35f;
            case "connect.encrypting" -> 0.5f;
            case "connect.negotiating" -> 0.6f;
            case "connect.joining" -> 0.75f;
            default -> 0.3f;
        };
    }

    /** With room for a Cancel button of buttonWidth, or 0 if there is none. */
    public static void draw(GuiGraphicsExtractor graphics, Component status, float progress, float buttonWidth) {
        long now = System.nanoTime();
        if (now - last > 1_000_000_000L) {
            shown = 0;
            last = now;
        }
        shown += (Math.clamp(progress, 0, 1) - shown) * (1 - (float) Math.exp(-(now - last) / 220_000_000.0));
        last = now;
        Recent goal = goal();
        String doing = Words.english(status);
        try (Canvas canvas = Canvas.open(graphics)) {
            Backdrop.draw(canvas);
            canvas.steps(0, 0, buttonWidth > 0 ? buttonWidth + Look.EDGE + 18 : 0, 96);
            if (goal != null) {
                drawTrack(canvas, goal);
            }
            drawTitle(canvas, goal == null ? doing : goal.name, goal == null ? "" : doing,
                canvas.width - buttonWidth - 120);
        }
    }

    private static void drawTrack(Canvas canvas, Recent goal) {
        float middle = canvas.height * 0.44f, high = BUBBLE + 28;
        float left = (canvas.width - TRACK) / 2, from = left + 14 + BUBBLE / 2, until = left + TRACK - 14 - BUBBLE / 2;
        canvas.pill(left, middle - high / 2, TRACK, high, Look.PAGE);
        canvas.pill(from, middle - 4, until - from, 8, Look.CARD_HOVER);
        // Your face stops next to the icon, not on top of it
        float at = from + (until - from - BUBBLE - 8) * shown;
        canvas.pill(from, middle - 4, Math.max(8, at - from), 8, Look.GOLD);
        Bubble.draw(canvas, goal, until, middle, BUBBLE, Look.CARD_HOVER);
        canvas.pill(at - BUBBLE / 2, middle - BUBBLE / 2, BUBBLE, BUBBLE, Look.PAGE);
        Player.bubble(canvas, at, middle, BUBBLE, Look.GOLD);
    }

    private static void drawTitle(Canvas canvas, String title, String more, float room) {
        float x = Look.EDGE + 28, bottom = canvas.height - Look.EDGE;
        float size = Math.clamp(50 * room / Math.max(1, canvas.textWidth(title, 50, Letters.WIDE)), 28, 50);
        canvas.text(canvas.fit(title, size, Letters.WIDE, room), x, bottom - (more.isEmpty() ? 48 : 78), size, Letters.WIDE,
            Look.TEXT, Canvas.Align.LEFT);
        canvas.text(canvas.fit(more, 17, Letters.SEMI, room), x, bottom - 38, 17, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
    }

    /** "Saving world" and other short messages. */
    public static void message(GuiGraphicsExtractor graphics, Component text) {
        try (Canvas canvas = Canvas.open(graphics)) {
            Backdrop.draw(canvas);
            canvas.steps(0, 0, 0, 0);
            drawTitle(canvas, Words.english(text), "", canvas.width - 80);
        }
    }
}
