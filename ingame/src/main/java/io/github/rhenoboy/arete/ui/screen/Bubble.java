package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** A world or server as a round bubble, with a gold ring around the chosen one. */
public class Bubble extends RoundButton {
    private final Recent recent;
    private final BooleanSupplier chosen;

    Bubble(Recent recent, BooleanSupplier chosen, Runnable action) {
        super(Style.SOFT, null, Component.literal(recent.name), chosen, action);
        this.recent = recent;
        this.chosen = chosen;
        this.setTooltip(Tooltip.create(this.getMessage()));
    }

    @Override
    protected void draw(Canvas canvas) {
        this.drawFocus(canvas);
        draw(canvas, this.recent, this.left + this.wide / 2, this.top + this.high / 2, this.high,
            this.chosen.getAsBoolean() ? Look.GOLD : Look.fade(Look.CARD_HOVER, this.glow));
    }

    static void draw(Canvas canvas, Recent recent, float x, float y, float size, int ring) {
        canvas.pill(x - size / 2, y - size / 2, size, size, ring);
        canvas.pill(x - size / 2 + 3, y - size / 2 + 3, size - 6, size - 6, Look.PAGE);
        float inside = size - 12;
        Identifier icon = recent.icon(canvas.pixels(inside));
        if (icon != null) {
            canvas.image(icon, x - inside / 2, y - inside / 2, inside);
            return;
        }
        canvas.pill(x - inside / 2, y - inside / 2, inside, inside, Look.CARD_HOVER);
        String letter = recent.name.isBlank() ? "?" : recent.name.strip().substring(0, recent.name.strip().offsetByCodePoints(0, 1));
        canvas.text(letter.toUpperCase(java.util.Locale.ROOT), x, y, inside * 0.42f, Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
    }
}
