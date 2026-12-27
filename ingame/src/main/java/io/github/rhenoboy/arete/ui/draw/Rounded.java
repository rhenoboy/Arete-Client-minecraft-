package io.github.rhenoboy.arete.ui.draw;

import io.github.rhenoboy.arete.ui.AreteUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Draws Minecraft's own buttons, sliders and other parts round. */
public final class Rounded {
    private static final float MOST = 10;

    private Rounded() {
    }

    /** False when this is not a part that Arete draws. */
    public static boolean draw(GuiGraphicsExtractor graphics, Identifier sprite, int x, int y, int w, int h, int color) {
        if (!AreteUi.SETTINGS.round || !sprite.getNamespace().equals("minecraft")) {
            return false;
        }
        String name = sprite.getPath();
        boolean part = name.startsWith("widget/") || name.startsWith("tooltip/") || name.startsWith("toast/")
            || name.startsWith("popup/");
        if (!part) {
            return false;
        }
        boolean bright = name.endsWith("_highlighted");
        String kind = bright ? name.substring(0, name.length() - "_highlighted".length()) : name;
        try (Canvas canvas = Canvas.openGui(graphics)) {
            canvas.alpha((color >>> 24) / 255f);
            switch (kind) {
                case "widget/button" -> body(canvas, x, y, w, h, bright ? Look.CARD_LIT : Look.CARD_HOVER);
                case "widget/button_disabled" -> body(canvas, x, y, w, h, Look.fade(Look.CARD, 0.8f));
                case "widget/slider" -> body(canvas, x, y, w, h, bright ? Look.CARD_HOVER : Look.CARD);
                case "widget/slider_handle" -> body(canvas, x, y + 1, w, h - 2, bright ? Look.GOLD : Look.HANDLE);
                case "widget/text_field" -> {
                    body(canvas, x, y, w, h, bright ? Look.TEXT_SOFT : Look.CARD_LIT);
                    canvas.round(x + 1, y + 1, w - 2, h - 2, Math.min(MOST, h / 2f) - 1, Look.PAGE);
                }
                case "widget/checkbox" -> {
                    canvas.pill(x, y, w, h, bright ? Look.TEXT_SOFT : Look.TEXT_DIM);
                    canvas.pill(x + 1, y + 1, w - 2, h - 2, Look.PAGE);
                }
                case "widget/checkbox_selected" -> {
                    canvas.pill(x, y, w, h, bright ? Look.GOLD_HOVER : Look.GOLD);
                    canvas.icon("check", x + w / 2f, y + h / 2f, w * 0.6f, Look.INK);
                }
                case "widget/tab" -> body(canvas, x + 2, y + 3, w - 4, h - 5, bright ? Look.CARD_HOVER : Look.fade(Look.CARD, 0.7f));
                case "widget/tab_selected" -> body(canvas, x + 2, y + 1, w - 4, h - 3, Look.CARD_LIT);
                case "widget/scroller" -> canvas.pill(x + 1, y, w - 2, h, Look.CARD_LIT);
                case "widget/scroller_background" -> canvas.pill(x + 1, y, w - 2, h, Look.fade(Look.CARD, 0.6f));
                case "popup/background" -> canvas.round(x, y, w, h, 14, Look.PAGE);
                // Minecraft draws the tooltip 9 pixels bigger than what you see of it
                case "tooltip/background" -> canvas.round(x + 5, y + 5, w - 10, h - 10, 7, Look.fade(Look.PAGE, 0.95f));
                case "tooltip/frame" -> {
                }
                case "toast/advancement", "toast/system" -> canvas.round(x + 1, y + 1, w - 2, h - 2, 12, Look.PAGE);
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    /** The world or server that you chose in a list. */
    public static void chosen(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int outline) {
        try (Canvas canvas = Canvas.openGui(graphics)) {
            canvas.round(x, y, w, h, 7, outline);
            canvas.round(x + 1, y + 1, w - 2, h - 2, 6, Look.PAGE);
        }
    }

    private static void body(Canvas canvas, float x, float y, float w, float h, int color) {
        canvas.round(x, y, w, h, Math.min(MOST, Math.min(w, h) / 2), color);
    }
}
