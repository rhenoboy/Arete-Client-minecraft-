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
        public float amount = 1;
        public float size = 1;
        /** The ring that runs outwards. */
        public boolean ring;
        /** Leaves Minecraft's own particles out. */
        public boolean clean = true;
        /** Which of {@link Burst.Tone}. */
        public int tone;

        /** For Gson. */
        private Effect() {
        }

        Effect(Burst.Shape shape, int ink, boolean ring) {
            this.shape = shape.ordinal();
            this.ink = ink;
            this.ring = ring;
        }

        public int color() {
            return INKS[Math.clamp(this.ink, 0, INKS.length - 1)];
        }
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

    public Map<Burst, Effect> effects = new EnumMap<>(Burst.class);
    public Cross cross = new Cross();
    public Hands hands = new Hands();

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
}
