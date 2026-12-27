package io.github.rhenoboy.arete.ui.draw;

/** The colours of the launcher's dark theme. Gold is only for what you can do next and for "on". */
public final class Look {
    public static final int PAGE = 0xFF16161A;
    public static final int CARD = 0xFF26262C;
    public static final int CARD_HOVER = 0xFF34343C;
    public static final int CARD_LIT = 0xFF484852;
    public static final int HANDLE = 0xFF6E6B78;
    public static final int GLASS = 0x99101014;
    public static final int TEXT = 0xFFF2F0EA;
    public static final int TEXT_SOFT = 0xFFB4B1B9;
    public static final int TEXT_DIM = 0xFF85828B;
    public static final int GOLD = 0xFFF2BB4B;
    public static final int GOLD_HOVER = 0xFFFFD071;
    public static final int INK = 0xFF16161A;

    /** The dark edge around a picture, and how round its corners are. */
    public static final float EDGE = 12;
    public static final float ROUND = 28;

    private Look() {
    }

    public static int fade(int color, float alpha) {
        int a = Math.round((color >>> 24) * Math.clamp(alpha, 0, 1));
        return color & 0xFFFFFF | a << 24;
    }

    public static int mix(int from, int to, float amount) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            out |= Math.round(a + (b - a) * Math.clamp(amount, 0, 1)) << shift;
        }
        return out;
    }

    /** Starts fast and lands softly. */
    public static float ease(float t) {
        float left = 1 - Math.clamp(t, 0, 1);
        return 1 - left * left * left;
    }
}
