package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.EnumMap;
import java.util.Map;

/** What the player chose for the PvP modules. Everything starts turned off. */
public final class Pvp {
    /** The colors for effects and the crosshair. */
    public static final int[] INKS = {Look.TEXT, Look.GOLD, 0xFFFF9A4A, 0xFFFF5A5A, 0xFFFF7AD0, 0xFFB98CFF, 0xFF6E9BFF, 0xFF56E1FF,
        0xFF6FF0A0};

    /** One of the effects in the world. */
    public static final class Effect {
        public boolean on;
        /** Which of {@link Burst.Shape}. */
        public int shape;
        /** Which of {@link Pvp#INKS}. */
        public int ink;
        /** The color of every second piece. */
        public int second;
        public float amount = 1;
        public float size = 1;
        /** The ring that runs outwards. */
        public boolean ring;
        /** A cut of light through the one you hit. */
        public boolean slash;
        /** Leaves Minecraft's own particles out. */
        public boolean clean = true;
        /** Which of {@link Burst.Tone}. */
        public int tone;

        /** For Gson. */
        private Effect() {
        }

        Effect(Burst.Shape shape, int ink, int second, boolean ring) {
            this.shape = shape.ordinal();
            this.ink = ink;
            this.second = second;
            this.ring = ring;
        }

        Effect cut() {
            this.slash = true;
            return this;
        }

        public int color() {
            return Pvp.ink(this.ink);
        }

        int colorOf(int piece) {
            return Pvp.ink(piece % 2 == 0 ? this.ink : this.second);
        }
    }

    static int ink(int number) {
        return INKS[Math.clamp(number, 0, INKS.length - 1)];
    }

    public static final class Cross {
        public boolean on;
        /** Which of {@link Crosshair.Shape}. */
        public int shape;
        public int ink = 7;
        public float length = 7;
        public float gap = 4;
        public float thick = 2;
        public boolean dot = true;
        public boolean round = true;
        public boolean edge = true;
    }

    /** How big things are in your own hands. */
    public static final class Hands {
        public boolean on;
        public float weapons = 0.75f;
        public float shield = 0.6f;
        public float totem = 0.6f;
        public float other = 0.8f;
        /** In blocks, up is more. */
        public float height;
    }

    /** The flames in front of your eyes. */
    public static final class Fire {
        public boolean on;
        /** 1 is as high as in Minecraft itself. */
        public float height = 0.4f;
    }

    /** The big totem on your screen when yours pops. */
    public static final class Pop {
        public boolean on;
        /** 0 leaves it out. */
        public float size = 0.4f;
    }

    /** The color of someone who takes damage. */
    public static final class Hurt {
        public boolean on;
        public int ink = 6;
        public float strength = 0.5f;
    }

    public Map<Burst, Effect> effects = new EnumMap<>(Burst.class);
    public Cross cross = new Cross();
    public Hands hands = new Hands();
    public Fire fire = new Fire();
    public Pop pop = new Pop();
    public Hurt hurt = new Hurt();

    public static Pvp get() {
        return AreteUi.SETTINGS.pvp;
    }

    public Effect effect(Burst burst) {
        return this.effects.computeIfAbsent(burst, Burst::first);
    }

    /** The drawing on the card of a module, around 0, 0. Says whether there is one. */
    public static boolean draw(Canvas canvas, String card) {
        switch (card) {
            case "crosshair" -> Crosshair.draw(canvas, 0, 0, 1.6f);
            case "hands" -> {
                canvas.icon("swords", -24, 0, 64, Look.fade(Look.TEXT, 0.35f));
                canvas.icon("swords", 36, 14, 34, Look.TEXT);
            }
            case "fire" -> {
                canvas.icon("flame", -24, 0, 64, Look.fade(Look.TEXT, 0.35f));
                canvas.icon("flame", 36, 18, 28, INKS[2]);
            }
            case "pop" -> {
                canvas.icon("totem", -24, 0, 64, Look.fade(Look.TEXT, 0.35f));
                canvas.icon("totem", 36, 14, 34, Look.GOLD);
            }
            case "hurt" -> {
                // Someone with and without the color
                Hurt mine = get().hurt;
                figure(canvas, -34, Look.fade(Look.TEXT, 0.45f));
                figure(canvas, 34, Look.mix(Look.TEXT, ink(mine.ink), mine.strength));
            }
            default -> {
                for (Burst burst : Burst.values()) {
                    if (card.equals(burst.card())) {
                        burst.preview(canvas, 0, 0, 1);
                        return true;
                    }
                }
                return false;
            }
        }
        return true;
    }

    private static void figure(Canvas canvas, float x, int color) {
        canvas.round(x - 9, -34, 18, 18, 4, color);
        canvas.round(x - 9, -14, 18, 24, 4, color);
        canvas.round(x - 19, -14, 8, 24, 3, color);
        canvas.round(x + 11, -14, 8, 24, 3, color);
        canvas.round(x - 9, 12, 8, 24, 3, color);
        canvas.round(x + 1, 12, 8, 24, 3, color);
    }
}
