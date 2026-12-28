package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;

/** What the party writes to each other. It is only here in the game, and gone with the party. */
final class Chat {
    static final int LONGEST = 200;
    private static final int KEPT = 100;
    private static final float SIZE = 15;
    private static final float LINE = 20;
    private static final float FACE = 34;
    private static final float APART = 8;
    /** A word without an end would not fit in a line. */
    private static final String TOO_LONG = "(\\S{36})(?=\\S)";

    private record Said(UUID by, String text) {
    }

    private static final List<Said> SAID = new ArrayList<>();
    private static String party;
    private static int unread;
    /** How many of the newest messages are below what you see. */
    private static int back;

    private Chat() {
    }

    /** Another party starts with nothing. */
    static void follow(State state) {
        String now = state.party() == null ? null : state.party().id();
        if (now == null || !now.equals(party)) {
            party = now;
            SAID.clear();
            unread = back = 0;
        }
    }

    static void hear(String from, UUID by, String text) {
        if (!from.equals(party)) {
            return;
        }
        SAID.add(new Said(by, text));
        if (SAID.size() > KEPT) {
            SAID.removeFirst();
        }
        Minecraft mc = Minecraft.getInstance();
        boolean open = mc.gui.screen() instanceof PartyScreen screen && screen.chats();
        if (by.equals(Social.self())) {
            back = 0;
        } else if (!open) {
            unread++;
            News.said(by, text);
        } else if (back > 0) {
            back++;
        }
    }

    static int unread() {
        return unread;
    }

    static void read() {
        unread = 0;
        back = 0;
    }

    static void scroll(int by) {
        back = Math.clamp(back + by, 0, Math.max(0, SAID.size() - 1));
    }

    /** The newest message is at the bottom. */
    static void draw(Canvas canvas, float x, float y, float wide, float high) {
        if (SAID.isEmpty()) {
            canvas.icon("friends", x + wide / 2, y + high / 2 - 40, 44, Look.CARD_LIT);
            canvas.text(Words.get("arete.party.chat.none"), x + wide / 2, y + high / 2 + 10, 18, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
            canvas.text(Words.get("arete.party.chat.none.more"), x + wide / 2, y + high / 2 + 36, 14, Letters.SEMI, Look.TEXT_SOFT,
                Canvas.Align.CENTER);
            return;
        }
        float floor = y + high;
        for (int i = SAID.size() - 1 - back; i >= 0; i--) {
            Said said = SAID.get(i);
            boolean own = said.by.equals(Social.self());
            // The name is only above the first of a row
            boolean first = !own && (i == 0 || !SAID.get(i - 1).by.equals(said.by));
            float most = wide * 0.72f;
            List<String> lines = canvas.lines(said.text.replaceAll(TOO_LONG, "$1 "), SIZE, Letters.SEMI, most, LONGEST);
            float widest = 0;
            for (String line : lines) {
                widest = Math.max(widest, canvas.textWidth(line, SIZE, Letters.SEMI));
            }
            float box = widest + 28, tall = lines.size() * LINE + 14, top = floor - tall;
            if (top - (first ? 20 : 0) < y) {
                return;
            }
            float left = own ? x + wide - box : x + FACE + 10;
            canvas.round(left, top, box, tall, 17, own ? Look.GOLD : Look.CARD);
            float middle = top + 7 + LINE / 2;
            for (String line : lines) {
                canvas.text(line, left + 14, middle, SIZE, Letters.SEMI, own ? Look.INK : Look.TEXT, Canvas.Align.LEFT);
                middle += LINE;
            }
            if (first) {
                Faces.draw(canvas, said.by, x + FACE / 2, top + 17, FACE, Look.PAGE);
                canvas.text(Names.name(said.by), left + 4, top - 11, 12, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.LEFT);
                top -= 20;
            }
            floor = top - APART;
        }
    }
}
