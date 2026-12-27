package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.UUID;
import net.minecraft.resources.Identifier;

final class Faces {
    private Faces() {
    }

    /** The round face of a player with x and y in the middle, on something of the color `behind`. */
    static void draw(Canvas canvas, UUID player, float x, float y, float size, int behind) {
        draw(canvas, player, x, y, size, behind, 1);
    }

    /** On something you can look through. */
    static void drawOnGlass(Canvas canvas, UUID player, float x, float y, float size) {
        Identifier skin = Names.skin(player);
        if (skin == null) {
            canvas.pill(x - size / 2, y - size / 2, size, size, Look.CARD_HOVER);
        } else {
            canvas.faceOnGlass(skin, x - size / 2, y - size / 2, size);
        }
    }

    /** From 1 for a clear face to 0 for nothing. */
    static void draw(Canvas canvas, UUID player, float x, float y, float size, int behind, float clear) {
        Identifier skin = Names.skin(player);
        if (skin == null) {
            canvas.pill(x - size / 2, y - size / 2, size, size, Look.CARD_HOVER);
        } else {
            canvas.face(skin, x - size / 2, y - size / 2, size, behind);
        }
        if (clear < 1) {
            canvas.pill(x - size / 2 - 1, y - size / 2 - 1, size + 2, size + 2, Look.fade(behind, 1 - clear));
        }
    }
}
