package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Minecraft's text field with a round look. */
final class SearchField extends EditBox {
    private static final float SIZE = 15;
    private float left;
    private float top;
    private float wide;
    private float high;

    SearchField(Font font, Component label, Consumer<String> changed) {
        super(font, 0, 0, label);
        this.setMaxLength(28);
        this.setResponder(changed);
    }

    SearchField place(float x, float y, float w, float h) {
        this.left = x;
        this.top = y;
        this.wide = w;
        this.high = h;
        float gui = Canvas.guiUnit();
        this.setRectangle(Math.round(w * gui), Math.round(h * gui), Math.round(x * gui), Math.round(y * gui));
        return this;
    }

    //#if 26.4
    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            boolean lit = this.isFocused();
            canvas.pill(this.left, this.top, this.wide, this.high, lit || this.isHovered() ? Look.CARD_HOVER : Look.CARD);
            float middle = this.top + this.high / 2, x = this.left + 46;
            canvas.icon("search", this.left + 26, middle, 17, lit ? Look.TEXT : Look.TEXT_DIM);
            String text = this.getValue();
            if (text.isEmpty() && !lit) {
                canvas.text(this.getMessage().getString(), x, middle, SIZE, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.LEFT);
            }
            canvas.text(canvas.fit(text, SIZE, Letters.SEMI, this.wide - 66), x, middle, SIZE, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            if (lit && System.nanoTime() / 500_000_000L % 2 == 0) {
                float before = canvas.textWidth(text.substring(0, this.getCursorPosition()), SIZE, Letters.SEMI);
                canvas.pill(x + Math.min(before, this.wide - 66) + 1, middle - 9, 2, 18, Look.GOLD);
            }
        }
    }
}
