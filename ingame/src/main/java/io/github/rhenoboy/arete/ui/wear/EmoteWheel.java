package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Hold the key, point at an emote and let go. Each emote is a bubble with you in it, doing it. */
public class EmoteWheel extends Screen {
    public static final KeyMapping KEY = new KeyMapping("key.arete.emotes", InputConstants.KEY_B, AreteUi.KEYS);
    private static final float RADIUS = 206;
    private static final float BUBBLE = 112;
    private static final float MIDDLE = 148;

    private final Emote[] emotes = Emote.values();
    private final Doll[] dolls = new Doll[this.emotes.length];
    private final float[] glows = new float[this.emotes.length];
    private final long opened = System.nanoTime();
    private long last = this.opened;
    private int chosen = -1;

    private EmoteWheel() {
        super(Words.of("arete.emotes"));
        for (int i = 0; i < this.dolls.length; i++) {
            this.dolls[i] = new Doll();
            this.dolls[i].pieces.putAll(Mine.wear().pieces());
            // They would fill the whole bubble
            this.dolls[i].pieces.remove(Slot.AURA);
            this.dolls[i].pieces.remove(Slot.ABOVE);
            this.dolls[i].emote = this.emotes[i];
        }
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new EmoteWheel());
    }

    private void done(boolean play) {
        this.onClose();
        if (play && this.chosen >= 0) {
            Mine.emote(this.emotes[this.chosen]);
        }
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (KEY.matches(event)) {
            this.done(true);
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int number = event.key() - InputConstants.KEY_1;
        if (number >= 0 && number < this.emotes.length) {
            this.chosen = number;
            this.done(true);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        this.done(true);
        return true;
    }

    /** The world stays clear behind it. */
    //#if 26.4
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        long now = System.nanoTime();
        float step = Math.min(0.1f, (now - this.last) / 1e9f), open = Look.ease((now - this.opened) / 2.2e8f);
        this.last = now;
        var mouse = this.minecraft.mouseHandler;
        var window = this.minecraft.getWindow();
        float unit = Canvas.unitNow(), width = window.getWidth() / unit, height = window.getHeight() / unit, zoom = Math.min(1, height / 720);
        float gui = Canvas.guiUnit();
        float dx = (float) mouse.getScaledXPos(window) / gui - width / 2, dy = (float) mouse.getScaledYPos(window) / gui - height / 2;
        int count = this.emotes.length;
        this.chosen = Math.hypot(dx, dy) < MIDDLE / 2 * zoom ? -1
            : Math.floorMod(Math.round((float) (Math.atan2(dx, -dy) / (2 * Math.PI) * count)), count);
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.alpha(open);
            canvas.rect(0, 0, width + 1, height + 1, Look.fade(Look.PAGE, 0.35f));
            float middleX = width / 2, middleY = height / 2, big = MIDDLE * zoom;
            canvas.pill(middleX - big / 2, middleY - big / 2, big, big, Look.PAGE);
            if (this.chosen < 0) {
                canvas.icon("logo", middleX, middleY - 2, 58 * zoom, Look.GOLD);
            } else {
                canvas.text(this.name(this.chosen), middleX, middleY - 8 * zoom, 21 * zoom, Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
                canvas.text(Words.get("arete.emotes.go"), middleX, middleY + 19 * zoom, 12.5f * zoom, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
            }
            for (int i = 0; i < count; i++) {
                this.glows[i] = Math.clamp(this.glows[i] + (i == this.chosen ? step : -step) * 7, 0, 1);
                float glow = Look.ease(this.glows[i]);
                double angle = 2 * Math.PI * i / count;
                float far = RADIUS * zoom * (0.6f + 0.4f * open) + 8 * glow, size = BUBBLE * zoom * (1 + 0.16f * glow);
                float x = middleX + far * (float) Math.sin(angle), y = middleY - far * (float) Math.cos(angle);
                if (glow > 0) {
                    canvas.pill(x - size / 2 - 5, y - size / 2 - 5, size + 10, size + 10, Look.fade(Look.GOLD, glow));
                }
                canvas.pill(x - size / 2, y - size / 2, size, size, Look.PAGE);
                canvas.pill(x - size / 2 + 5, y - size / 2 + 5, size - 10, size - 10, Look.mix(Look.CARD, 0xFF6A58A8, 0.25f + 0.4f * glow));
                graphics.pose().pushMatrix();
                graphics.pose().identity();
                this.dolls[i].draw(graphics, x - size / 2, y - size / 2, size, size, 60 * zoom * (1 + 0.16f * glow), 18, 3);
                graphics.pose().popMatrix();
                canvas.pill(x + size * 0.27f, y + size * 0.27f, 22 * zoom, 22 * zoom, glow > 0.5f ? Look.GOLD : Look.CARD_LIT);
                canvas.text(String.valueOf(i + 1), x + size * 0.27f + 11 * zoom, y + size * 0.27f + 11 * zoom, 12 * zoom, Letters.SEMI,
                    glow > 0.5f ? Look.INK : Look.TEXT, Canvas.Align.CENTER);
            }
        }
    }

    private String name(int i) {
        return Words.get("arete.wear." + this.emotes[i].id());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
