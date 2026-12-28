package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.Player;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Your party in the menus: everybody who has the game open stands there with you. */
public final class Lineup {
    /** Around you, in parts of your height: how far to the side and how far back. Who is further back is drawn first. */
    private static final float[][] PLACES = {{0.56f, 0}, {-0.56f, 0}, {0.28f, 1}, {-0.28f, 1}, {0.84f, 1}, {1.12f, 0}, {1.4f, 1}};
    private static final float BACK = 0.13f;
    private static final float SMALLER = 0.88f;
    private static final float LIST_TALL = 210;
    private static final float LIST_LEAST = 64;
    /** Half of a list of Minecraft, with the bar next to it. */
    private static final float LIST_HALF = 163;

    private final Map<UUID, Player> bodies = new HashMap<>();

    /** The others who are here, in the order in which they joined. */
    public static List<UUID> others() {
        State state = Social.state();
        List<UUID> others = new ArrayList<>();
        if (state != null && state.party() != null && Social.status() == Social.Status.ON) {
            for (State.Friend member : state.party().members()) {
                if (member.here() && !member.player().equals(Social.self())) {
                    others.add(member.player());
                }
            }
        }
        return others.size() > PLACES.length ? others.subList(0, PLACES.length) : others;
    }

    private Player body(UUID player) {
        Minecraft mc = Minecraft.getInstance();
        return this.bodies.computeIfAbsent(player, id -> player.equals(Social.self()) ? new Player(mc)
            : new Player(mc, () -> Names.look(player)));
    }

    /** Draws the shadow of somebody who stands this far from you. */
    public interface Shadow {
        void draw(Canvas canvas, float right, float down);
    }

    /** Stands around you, on both sides and behind you. */
    public void around(GuiGraphicsExtractor graphics, List<UUID> others, float x, float floor, float tall, float mouseX, float mouseY,
        Shadow shadow) {
        for (int row = 1; row >= 0; row--) {
            for (int i = 0; i < others.size(); i++) {
                float[] place = PLACES[i];
                if (place[1] != row) {
                    continue;
                }
                float right = place[0] * tall, up = row * BACK * tall, high = row == 1 ? tall * SMALLER : tall;
                try (Canvas canvas = Canvas.open(graphics)) {
                    shadow.draw(canvas, right, -up);
                }
                this.body(others.get(i)).draw(graphics, x + right, floor - up, high, mouseX, mouseY);
            }
        }
    }

    /** The names above them. Those in the back are higher, so that no name is on top of another. */
    public static void names(Canvas canvas, List<UUID> others, float x, float floor, float tall) {
        for (int i = 0; i < others.size(); i++) {
            float[] place = PLACES[i];
            float top = place[1] == 1 ? BACK * tall + tall * SMALLER + 52 : tall + 22;
            name(canvas, others.get(i), x + place[0] * tall, floor - top, tall * 0.54f);
        }
    }

    /** With a gold edge for who talks. */
    private static void name(Canvas canvas, UUID player, float middle, float y, float most) {
        String name = canvas.fit(Names.name(player), 13, Letters.SEMI, most - 22);
        float wide = canvas.textWidth(name, 13, Letters.SEMI) + 22;
        if (Voice.isSpeaking(player)) {
            canvas.pill(middle - wide / 2 - 2, y - 14, wide + 4, 28, Look.GOLD);
        }
        canvas.pill(middle - wide / 2, y - 12, wide, 24, Voice.isSpeaking(player) ? Look.CARD : Look.GLASS);
        canvas.text(name, middle, y, 13, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
    }

    /** Next to a list of Minecraft: you on the left, the next one on the right, and so on. Above each other when it is narrow. */
    public void besideList(GuiGraphicsExtractor graphics, float mouseX, float mouseY) {
        List<UUID> others = others();
        if (others.isEmpty()) {
            return;
        }
        List<UUID> all = new ArrayList<>(others);
        all.addFirst(Social.self());
        float gui = Canvas.guiUnit(), width, height;
        try (Canvas canvas = Canvas.open(graphics)) {
            width = canvas.width;
            height = canvas.height;
        }
        float room = width / 2 - LIST_HALF / gui;
        if (room < LIST_LEAST) {
            return;
        }
        int side = (all.size() + 1) / 2;
        int columns = Math.clamp((int) (room / (LIST_TALL * 0.6f)), 1, side), rows = (side + columns - 1) / columns;
        float step = room / columns, high = (height - 90) / rows;
        float tall = Math.min(LIST_TALL, Math.min(step / 0.6f, high - 48));
        step = Math.min(step, LIST_TALL * 0.7f);
        high = tall + 48;
        float[][] places = new float[all.size()][];
        for (int i = 0; i < places.length; i++) {
            int place = i / 2, row = place / columns, here = i % 2 == 0 ? side : all.size() / 2;
            int inRow = Math.min(columns, here - row * columns);
            float x = room / 2 + (place % columns - (inRow - 1) / 2f) * step;
            places[i] = new float[] {i % 2 == 0 ? x : width - x, height - 60 - row * high};
        }
        for (int i = 0; i < places.length; i++) {
            this.body(all.get(i)).draw(graphics, places[i][0], places[i][1], tall, mouseX / gui, mouseY / gui);
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            for (int i = 0; i < places.length; i++) {
                name(canvas, all.get(i), places[i][0], places[i][1] + 20, step - 6);
            }
        }
    }
}
