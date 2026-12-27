package io.github.rhenoboy.arete.ui.hud;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Settings.Place;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.AretePauseScreen;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Something small on the screen while you play. */
public enum HudPart {
    FPS(0.01f, 0.02f, 92, 34) {
        @Override
        void content(Canvas canvas, Minecraft mc, float x, float y) {
            this.value(canvas, x, y, String.valueOf(mc.getFps()), "FPS");
        }
    },
    PING(0.01f, 0.08f, 92, 34) {
        @Override
        void content(Canvas canvas, Minecraft mc, float x, float y) {
            var info = mc.player == null ? null : mc.player.connection.getPlayerInfo(mc.player.getUUID());
            this.value(canvas, x, y, info == null ? "0" : String.valueOf(info.getLatency()), "ms");
        }
    },
    CLICKS(0.01f, 0.14f, 122, 34) {
        @Override
        void content(Canvas canvas, Minecraft mc, float x, float y) {
            this.value(canvas, x, y, Clicks.left() + " | " + Clicks.right(), "CPS");
        }
    },
    CLOCK(0.99f, 0.02f, 122, 34) {
        @Override
        void content(Canvas canvas, Minecraft mc, float x, float y) {
            long time = mc.level == null ? 0 : mc.level.getOverworldClockTime();
            this.value(canvas, x, y, AretePauseScreen.clock(time), "D" + (time / 24000 + 1));
        }
    },
    COORDINATES(0.99f, 0.08f, 176, 34) {
        @Override
        void content(Canvas canvas, Minecraft mc, float x, float y) {
            String text = mc.player == null ? "120  64  -38"
                : mc.player.getBlockX() + "  " + mc.player.getBlockY() + "  " + mc.player.getBlockZ();
            canvas.text(text, x + this.width / 2, y + this.height / 2, 15, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
        }
    },
    KEYS(0.01f, 0.6f, 132, 132) {
        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            var options = mc.options;
            key(canvas, x + 46, y, 40, options.keyUp);
            key(canvas, x, y + 46, 40, options.keyLeft);
            key(canvas, x + 46, y + 46, 40, options.keyDown);
            key(canvas, x + 92, y + 46, 40, options.keyRight);
            key(canvas, x, y + 92, 132, options.keyJump);
        }

        private static void key(Canvas canvas, float x, float y, float wide, KeyMapping key) {
            boolean down = key.isDown();
            canvas.round(x, y, wide, 40, 14, down ? Look.GOLD : Look.GLASS);
            int color = down ? Look.INK : Look.TEXT;
            if (wide > 40) {
                canvas.pill(x + wide / 2 - 22, y + 18, 44, 4, color);
            } else {
                String name = canvas.fit(key.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT), 16, Letters.SEMI, 34);
                canvas.text(name, x + 20, y + 20, 16, Letters.SEMI, color, Canvas.Align.CENTER);
            }
        }
    };

    private final float startX;
    private final float startY;
    public final float width;
    public final float height;

    HudPart(float startX, float startY, float width, float height) {
        this.startX = startX;
        this.startY = startY;
        this.width = width;
        this.height = height;
    }

    public String id() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    public Place place() {
        return AreteUi.SETTINGS.hud.computeIfAbsent(this.id(), id -> new Place(false, this.startX, this.startY));
    }

    public float x(Canvas canvas) {
        return this.place().x * (canvas.width - this.width);
    }

    public float y(Canvas canvas) {
        return this.place().y * (canvas.height - this.height);
    }

    void draw(Canvas canvas, Minecraft mc, float x, float y) {
        canvas.pill(x, y, this.width, this.height, Look.GLASS);
        this.content(canvas, mc, x, y);
    }

    void content(Canvas canvas, Minecraft mc, float x, float y) {
    }

    /** A number with its unit in a softer color, together in the middle. */
    void value(Canvas canvas, float x, float y, String number, String unit) {
        float first = canvas.textWidth(number, 16, Letters.SEMI), second = canvas.textWidth(unit, 12, Letters.SEMI);
        float left = x + (this.width - first - second - 6) / 2, middle = y + this.height / 2;
        canvas.text(number, left, middle, 16, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        canvas.text(unit, left + first + 6, middle, 12, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
    }

    /** In the game: everything that is on. */
    public static void drawAll(net.minecraft.client.gui.GuiGraphicsExtractor graphics) {
        boolean any = false;
        for (HudPart part : values()) {
            any |= part.place().on;
        }
        if (!any) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try (Canvas canvas = Canvas.open(graphics)) {
            for (HudPart part : values()) {
                if (part.place().on) {
                    part.draw(canvas, mc, part.x(canvas), part.y(canvas));
                }
            }
        }
    }

    /** On a card or while moving it. */
    public void preview(Canvas canvas, float x, float y) {
        this.draw(canvas, Minecraft.getInstance(), x, y);
    }
}
