package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A button in the launcher's look. It is a normal Minecraft button, so Tab, Enter and the narrator work. */
public class RoundButton extends AbstractButton {
    public enum Style {
        /** The one thing to do next. */
        GOLD,
        /** On the dark edge. */
        SOFT,
        /** On the dark edge, without a shape until the mouse is on it. */
        BARE,
        /** Turned on or off: gold when on. */
        SWITCH
    }

    private final Runnable action;
    protected final Style style;
    private final String icon;
    private final BooleanSupplier on;
    protected float left;
    protected float top;
    protected float wide;
    protected float high;
    protected float glow;
    private long last = System.nanoTime();

    public RoundButton(Style style, String icon, Component label, BooleanSupplier on, Runnable action) {
        super(0, 0, 0, 0, label);
        this.style = style;
        this.icon = icon;
        this.on = on;
        this.action = action;
    }

    public static RoundButton text(Style style, String icon, Component label, Runnable action) {
        return new RoundButton(style, icon, label, () -> false, action);
    }

    /** Only an icon, the label shows when the mouse is on it. */
    public static RoundButton icon(Style style, String icon, Component label, Runnable action) {
        RoundButton button = new RoundButton(style, icon, label, () -> false, action) {
            @Override
            protected boolean showsLabel() {
                return false;
            }
        };
        button.setTooltip(Tooltip.create(label));
        return button;
    }

    protected boolean showsLabel() {
        return this.style != Style.SWITCH;
    }

    public RoundButton place(float x, float y, float w, float h) {
        this.left = x;
        this.top = y;
        this.wide = w;
        this.high = h;
        float gui = Canvas.guiUnit();
        int x0 = Math.round(x * gui), y0 = Math.round(y * gui);
        this.setRectangle(Math.round((x + w) * gui) - x0, Math.round((y + h) * gui) - y0, x0, y0);
        return this;
    }

    /** Whether it is there at all, and whether it can be pressed. */
    public void show(boolean there, boolean works) {
        this.visible = there;
        this.active = works;
    }

    /** How wide the button wants to be for its label. */
    public float wants() {
        float text = Canvas.textWidth(this.getMessage().getString(), this.size(), this.face(), Canvas.unitNow());
        return text + (this.icon != null ? this.size() + 10 : 0) + (this.style == Style.GOLD ? 64 : 36);
    }

    protected float size() {
        return this.style == Style.GOLD ? 20 : 15;
    }

    private Letters face() {
        return this.style == Style.GOLD ? Letters.WIDE : Letters.SEMI;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        this.action.run();
    }

    //#if 26.4
    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        long now = System.nanoTime();
        float step = (now - this.last) / 120_000_000f;
        this.last = now;
        this.glow = Math.clamp(this.glow + (this.isLit() && this.active ? step : -step), 0, 1);
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.alpha(this.alpha * (this.active ? 1 : 0.4f));
            this.draw(canvas);
        }
    }

    private boolean isLit() {
        return this.isHovered() || this.isFocused();
    }

    /** A light line around the button that Tab went to. */
    protected void drawFocus(Canvas canvas) {
        if (this.isFocused() && net.minecraft.client.Minecraft.getInstance().getLastInputType().isKeyboard()) {
            canvas.pill(this.left - 4, this.top - 4, this.wide + 8, this.high + 8, Look.TEXT);
            canvas.pill(this.left - 2, this.top - 2, this.wide + 4, this.high + 4, Look.PAGE);
        }
    }

    protected void draw(Canvas canvas) {
        this.drawFocus(canvas);
        boolean gold = this.style == Style.GOLD || this.style == Style.SWITCH && this.on.getAsBoolean();
        int fill = gold ? Look.mix(Look.GOLD, Look.GOLD_HOVER, this.glow)
            : this.style == Style.BARE ? Look.fade(Look.CARD_HOVER, this.glow)
            : Look.mix(Look.CARD, Look.CARD_HOVER, this.glow);
        int ink = gold ? Look.INK : this.style == Style.BARE ? Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow) : Look.TEXT;
        canvas.pill(this.left, this.top, this.wide, this.high, fill);

        float middle = this.top + this.high / 2;
        if (!this.showsLabel()) {
            String shown = this.style == Style.SWITCH ? this.on.getAsBoolean() ? "check" : "plus" : this.icon;
            canvas.icon(shown, this.left + this.wide / 2, middle, this.high * 0.44f, ink);
            return;
        }
        float room = this.wide - 24 - (this.icon != null ? this.size() + 10 : 0);
        String text = canvas.fit(this.getMessage().getString(), this.size(), this.face(), room);
        float width = canvas.textWidth(text, this.size(), this.face());
        float x = this.left + (this.wide - width) / 2;
        if (this.icon != null) {
            x += (this.size() + 10) / 2;
            canvas.icon(this.icon, x - 10 - this.size() / 2, middle, this.size(), ink);
        }
        canvas.text(text, x, middle, this.size(), this.face(), ink, Canvas.Align.LEFT);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
