package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** Drag the things on your screen to where you want them. */
public class MoveScreen extends Screen {
    private static final float SNAP = 8;

    private final Screen parent;
    private HudPart held;
    private float gripX;
    private float gripY;

    public MoveScreen(Screen parent) {
        super(Component.translatable("arete.move"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;
        RoundButton done = RoundButton.text(Style.GOLD, "check", Component.translatable("gui.done"), this::onClose);
        float wide = Math.max(170, done.wants());
        this.addRenderableWidget(done.place((width - wide) / 2, height / 2 + 10, wide, 56));
    }

    private static HudPart at(float x, float y, float width, float height) {
        HudPart found = null;
        for (HudPart part : HudPart.values()) {
            float left = part.place().x * (width - part.width), top = part.place().y * (height - part.height);
            if (part.place().on && x >= left && x < left + part.width && y >= top && y < top + part.height) {
                found = part;
            }
        }
        return found;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (super.mouseClicked(event, twice)) {
            return true;
        }
        float gui = Canvas.guiUnit(), x = (float) event.x() / gui, y = (float) event.y() / gui;
        this.held = at(x, y, this.width / gui, this.height / gui);
        if (this.held != null) {
            this.gripX = x - this.held.place().x * (this.width / gui - this.held.width);
            this.gripY = y - this.held.place().y * (this.height / gui - this.held.height);
        }
        return this.held != null;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.held == null) {
            return super.mouseDragged(event, dx, dy);
        }
        float gui = Canvas.guiUnit();
        float roomX = this.width / gui - this.held.width, roomY = this.height / gui - this.held.height;
        this.held.place().x = snap((float) event.x() / gui - this.gripX, roomX) / roomX;
        this.held.place().y = snap((float) event.y() / gui - this.gripY, roomY) / roomY;
        return true;
    }

    /** Sticks to the edge and to the middle. */
    private static float snap(float at, float room) {
        for (float line : new float[] {Look.EDGE, room / 2, room - Look.EDGE}) {
            if (Math.abs(at - line) < SNAP) {
                return line;
            }
        }
        return Math.clamp(at, 0, room);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.held != null) {
            this.held = null;
            AreteUi.SETTINGS.save();
        }
        return super.mouseReleased(event);
    }

    //#if 26.4
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
    }
    //#else
    //$ @Override
    //$ public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //$ }
    //#endif

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        float mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        float gui = Canvas.guiUnit();
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.rect(0, 0, canvas.width + 1, canvas.height + 1, Look.fade(Look.PAGE, 0.45f));
            HudPart over = this.held != null ? this.held : at(mouseX / gui, mouseY / gui, canvas.width, canvas.height);
            boolean any = false;
            for (HudPart part : HudPart.values()) {
                if (part.place().on) {
                    any = true;
                    float x = part.x(canvas), y = part.y(canvas);
                    if (part == over) {
                        canvas.round(x - 5, y - 5, part.width + 10, part.height + 10, 22, Look.GOLD);
                        canvas.round(x - 2, y - 2, part.width + 4, part.height + 4, 19, Look.PAGE);
                    }
                    part.preview(canvas, x, y);
                }
            }
            canvas.text(I18n.get(any ? "arete.move.how" : "arete.move.none"), canvas.width / 2, canvas.height / 2 - 26, 22,
                Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
        }
        for (var child : this.children()) {
            if (child instanceof Renderable thing) {
                //#if 26.4
                thing.extractRenderState(graphics);
                //#else
                //$ thing.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
    }

    @Override
    public void onClose() {
        var mc = this.minecraft;
        mc.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
