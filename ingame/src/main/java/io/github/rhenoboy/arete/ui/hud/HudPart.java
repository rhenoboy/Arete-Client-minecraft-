package io.github.rhenoboy.arete.ui.hud;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Settings.Place;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.AretePauseScreen;
import io.github.rhenoboy.arete.ui.party.PartyPart;
import io.github.rhenoboy.arete.ui.party.Social;
import io.github.rhenoboy.arete.ui.pvp.Bag;
import io.github.rhenoboy.arete.ui.pvp.Fights;
import io.github.rhenoboy.arete.ui.pvp.Shield;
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
            this.write(canvas, text, x + this.width / 2, y + this.height / 2, 15, this.ink(), Canvas.Align.CENTER);
        }
    },
    KEYS(0.01f, 0.6f, 132, 132) {
        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            var options = mc.options;
            this.key(canvas, x + 46, y, 40, options.keyUp);
            this.key(canvas, x, y + 46, 40, options.keyLeft);
            this.key(canvas, x + 46, y + 46, 40, options.keyDown);
            this.key(canvas, x + 92, y + 46, 40, options.keyRight);
            this.key(canvas, x, y + 92, 132, options.keyJump);
        }

        private void key(Canvas canvas, float x, float y, float wide, KeyMapping key) {
            boolean down = key.isDown();
            if (down || this.place().glass) {
                canvas.round(x, y, wide, 40, 14, down ? Look.GOLD : Look.GLASS);
            }
            int color = down ? Look.INK : this.ink();
            if (wide > 40) {
                canvas.pill(x + wide / 2 - 22, y + 18, 44, 4, color);
            } else {
                String name = canvas.fit(key.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT), 16, Letters.SEMI, 34);
                this.write(canvas, name, x + 20, y + 20, 16, color, Canvas.Align.CENTER);
            }
        }
    },
    PARTY(0.01f, 0.24f, 176, 130) {
        @Override
        public boolean exists() {
            return Social.exists();
        }

        @Override
        boolean startsOn() {
            return true;
        }

        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            PartyPart.draw(canvas, x, y, this.width, this.place().glass, this.ink());
        }

        @Override
        boolean empty() {
            return PartyPart.empty();
        }
    },
    SHIELD(0.5f, 0.855f, 134, 38) {
        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            Shield.draw(canvas, this.width, this.height, this.place().glass, this.ink());
        }

        @Override
        boolean empty() {
            return Shield.missing();
        }
    },
    TOTEMS(0.78f, 0.985f, 84, 38) {
        @Override
        void content(Canvas canvas, Minecraft mc, float x, float y) {
            int count = Shield.totems();
            int color = count == 0 ? Shield.RED : this.ink();
            canvas.icon("totem", x + 27, y + this.height / 2, 21, color);
            this.write(canvas, String.valueOf(count), x + 46, y + this.height / 2, 18, color, Canvas.Align.LEFT);
        }
    },
    COMBO(0.36f, 0.5f, 134, 42) {
        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            Bag.drawCombo(canvas, this.width, this.height, this.place().glass, this.ink());
        }

        @Override
        boolean empty() {
            // One hit is not a combo yet
            return Fights.combo() < 2;
        }
    },
    COOLDOWNS(0.64f, 0.5f, 134, 36) {
        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            Bag.drawWaits(canvas, this.width, this.place().glass, this.ink());
        }

        @Override
        boolean empty() {
            return Bag.noWaits();
        }
    },
    SUPPLIES(0.99f, 0.925f, 316, 36) {
        @Override
        void draw(Canvas canvas, Minecraft mc, float x, float y) {
            Bag.drawSupplies(canvas, this.width, this.height, this.place().x, this.place().glass, this.ink());
        }

        @Override
        boolean empty() {
            return Bag.noSupplies();
        }

        @Override
        public float cardWidth() {
            return Bag.wide();
        }
    };

    /** The colors a player can choose from. */
    public static final int[] INKS = {Look.TEXT, Look.GOLD, 0xFF8FD6FF, 0xFF9BE28B, 0xFFFF9C8A, 0xFFD3AEFF};

    private final String id = this.name().toLowerCase(Locale.ROOT);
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
        return this.id;
    }

    public Place place() {
        return AreteUi.SETTINGS.hud.computeIfAbsent(this.id, id -> new Place(this.startsOn(), this.startX, this.startY));
    }

    /** Whether this can be shown at all in this game. */
    public boolean exists() {
        return true;
    }

    public boolean isOn() {
        return this.exists() && this.place().on;
    }

    boolean startsOn() {
        return false;
    }

    /** Nothing to tell right now. */
    boolean empty() {
        return false;
    }

    /** What of it is really used, to fill its card. */
    public float cardWidth() {
        return this.width;
    }

    public float wide() {
        return this.width * this.place().size;
    }

    public float high() {
        return this.height * this.place().size;
    }

    int ink() {
        return INKS[Math.clamp(this.place().ink, 0, INKS.length - 1)];
    }

    /** Letters, with a shadow when there is no pill behind them. */
    void write(Canvas canvas, String text, float x, float y, float size, int color, Canvas.Align align) {
        if (!this.place().glass) {
            canvas.text(text, x + 1.2f, y + 1.2f, size, Letters.SEMI, Look.fade(Look.PAGE, 0.75f), align);
        }
        canvas.text(text, x, y, size, Letters.SEMI, color, align);
    }

    public float x(Canvas canvas) {
        return this.place().x * (canvas.width - this.wide());
    }

    public float y(Canvas canvas) {
        return this.place().y * (canvas.height - this.high());
    }

    void draw(Canvas canvas, Minecraft mc, float x, float y) {
        if (this.place().glass) {
            canvas.pill(x, y, this.width, this.height, Look.GLASS);
        }
        this.content(canvas, mc, x, y);
    }

    void content(Canvas canvas, Minecraft mc, float x, float y) {
    }

    /** A number with its unit in a softer color, together in the middle. */
    void value(Canvas canvas, float x, float y, String number, String unit) {
        float first = canvas.textWidth(number, 16, Letters.SEMI), second = canvas.textWidth(unit, 12, Letters.SEMI);
        float left = x + (this.width - first - second - 6) / 2, middle = y + this.height / 2;
        this.write(canvas, number, left, middle, 16, this.ink(), Canvas.Align.LEFT);
        this.write(canvas, unit, left + first + 6, middle, 12, Look.mix(this.ink(), Look.TEXT_DIM, 0.45f), Canvas.Align.LEFT);
    }

    /** In the game: everything that is on. */
    public static void drawAll(net.minecraft.client.gui.GuiGraphicsExtractor graphics) {
        boolean any = false;
        for (HudPart part : values()) {
            any |= part.isOn() && !part.empty();
        }
        if (!any) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try (Canvas canvas = Canvas.open(graphics)) {
            for (HudPart part : values()) {
                if (part.isOn() && !part.empty()) {
                    part.preview(canvas, part.x(canvas), part.y(canvas), part.place().size);
                }
            }
        }
    }

    /** On a card, or on the screen itself. */
    public void preview(Canvas canvas, float x, float y, float size) {
        try (Canvas own = canvas.zoomed(x, y, size)) {
            this.draw(own, Minecraft.getInstance(), 0, 0);
        }
    }
}
