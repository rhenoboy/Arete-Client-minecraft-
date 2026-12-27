package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.ModsScreen;
import io.github.rhenoboy.arete.ui.screen.MoveScreen;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;

/** The others in your party while you play, and who is talking. */
public final class PartyPart {
    private static final float ROW = 30;
    private static final float ROUND = 20;
    private static final int MOST = 4;

    private PartyPart() {
    }

    public static boolean empty() {
        return others().isEmpty();
    }

    private static List<UUID> others() {
        State state = Social.state();
        return state == null || state.party() == null ? List.of() : state.party().members().stream()
            .map(State.Friend::player).filter(player -> !player.equals(Social.self())).toList();
    }

    public static void draw(Canvas canvas, float x, float y, float width, boolean glass, int ink) {
        List<UUID> players = others();
        var mc = Minecraft.getInstance();
        var screen = mc.gui.screen();
        if (players.isEmpty() || screen instanceof ModsScreen || screen instanceof MoveScreen) {
            // On a card and while moving things: you, and room for the rest
            players = Arrays.asList(Social.self(), null, null, null);
        }
        int left = players.size() > MOST ? players.size() - MOST + 1 : 0;
        if (left > 0) {
            // Who talks is always there
            players = players.stream().sorted(Comparator.comparing(player -> !Voice.isSpeaking(player))).limit(MOST - 1).toList();
        }
        int rows = players.size() + (left > 0 ? 1 : 0);
        if (glass) {
            canvas.round(x, y, width, rows * ROW + 10, ROUND, Look.GLASS);
        }
        float middle = y + 5 + ROW / 2;
        for (UUID player : players) {
            float face = x + 21;
            if (player == null) {
                canvas.pill(face - 11, middle - 11, 22, 22, Look.CARD_LIT);
                canvas.pill(x + 40, middle - 4, 70, 8, Look.CARD_LIT);
            } else {
                boolean speaking = Voice.isSpeaking(player), muted = Voice.isIn(player) && Voice.isMuted(player);
                if (speaking) {
                    canvas.pill(face - 13, middle - 13, 26, 26, Look.GOLD);
                }
                Faces.drawOnGlass(canvas, player, face, middle, 22);
                String name = canvas.fit(Names.name(player), 14, Letters.SEMI, width - 40 - (muted ? 32 : 12));
                write(canvas, name, x + 40, middle, glass, speaking ? Look.GOLD : ink);
                if (muted) {
                    canvas.icon("mic_off", x + width - 18, middle, 14, Look.TEXT_SOFT);
                }
            }
            middle += ROW;
        }
        if (left > 0) {
            write(canvas, "+" + left, x + 40, middle, glass, Look.TEXT_SOFT);
        }
    }

    private static void write(Canvas canvas, String text, float x, float middle, boolean glass, int color) {
        if (!glass) {
            canvas.text(text, x + 1.2f, middle + 1.2f, 14, Letters.SEMI, Look.fade(Look.PAGE, 0.75f), Canvas.Align.LEFT);
        }
        canvas.text(text, x, middle, 14, Letters.SEMI, color, Canvas.Align.LEFT);
    }
}
