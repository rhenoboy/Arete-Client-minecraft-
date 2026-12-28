package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Quaternionf;

/**
 * What floats around a player. Not real particles: every bit follows its own fixed way, so it costs little and looks the
 * same for everybody. The feet are at y = 24 pixels.
 */
final class Auras {
    private static final float FEET = 24;
    private static final float TURN = (float) (2 * Math.PI);

    private Auras() {
    }

    private static float sin(double x) {
        return (float) Math.sin(x);
    }

    private static float cos(double x) {
        return (float) Math.cos(x);
    }

    /** A number from 0 to 1 that is always the same for the same i. */
    private static float luck(int i, int which) {
        float x = sin(i * 12.9898 + which * 78.233) * 43758.547f;
        return x - (float) Math.floor(x);
    }

    private interface Bits {
        void draw(PoseStack stack, VertexConsumer to, boolean glow);
    }

    private static void bits(Frame frame, boolean glows, Bits bits) {
        frame.paint(RenderTypes.entityCutout(Model.PALETTE), (pose, to) -> bits.draw(from(pose), to, false));
        if (glows) {
            frame.paint(RenderTypes.eyes(Model.PALETTE), (pose, to) -> bits.draw(from(pose), to, true));
        }
    }

    private static PoseStack from(PoseStack.Pose pose) {
        PoseStack stack = new PoseStack();
        stack.last().set(pose);
        return stack;
    }

    private static void bit(PoseStack stack, VertexConsumer to, float x, float y, float z, Quaternionf turn, float wide, float high,
                            float deep, int color, float glow, int light) {
        stack.pushPose();
        stack.translate(x * Frame.PIXEL, y * Frame.PIXEL, z * Frame.PIXEL);
        stack.rotateAround(turn, 0, 0, 0);
        Model.box(stack.last(), to, -wide / 2, -high / 2, -deep / 2, wide / 2, high / 2, deep / 2, color,
            glow < 0 ? -1 : Frame.glow(glow), light);
        stack.popPose();
    }

    /** Two golden rings that turn around each other, each with a star on it. */
    static void orbit(Frame frame) {
        float age = frame.age();
        int gold = Model.color("gold*"), white = Model.color("white*");
        bits(frame, true, (stack, to, glow) -> {
            for (int ring = 0; ring < 2; ring++) {
                float way = ring == 0 ? 1 : -1, radius = 15.5f - ring * 2.2f;
                stack.pushPose();
                stack.translate(0, (11 + 0.8f * sin(age * 0.05 + ring * 2)) * Frame.PIXEL, 0);
                stack.rotateAround(new Quaternionf().rotationYXZ(age * 0.018f * way, 0, way * (0.42f + 0.06f * sin(age * 0.04))), 0, 0, 0);
                int parts = 56;
                float star = age * 0.075f * way;
                for (int i = 0; i < parts; i++) {
                    float angle = i * TURN / parts;
                    // The light runs behind the star and fades
                    float behind = ((star - angle) * way % TURN + TURN) % TURN / TURN;
                    float bright = 0.18f + 0.82f * (float) Math.pow(1 - behind, 3);
                    float thick = 0.32f + 0.45f * (float) Math.pow(1 - behind, 4);
                    bit(stack, to, radius * cos(angle), 0, radius * sin(angle), new Quaternionf().rotationY(-angle), thick, thick,
                        radius * TURN / parts * 1.04f, gold, glow ? bright : -1, Frame.FULL_LIGHT);
                }
                float big = 1.5f + 0.35f * sin(age * 0.35 + ring);
                for (int k = 0; k < 3; k++) {
                    bit(stack, to, radius * cos(star), 0, radius * sin(star), new Quaternionf().rotationXYZ(age * 0.06f, age * 0.08f, 0),
                        k == 0 ? big * 1.9f : 0.5f, k == 1 ? big * 1.9f : 0.5f, k == 2 ? big * 1.9f : 0.5f, white, glow ? 1 : -1,
                        Frame.FULL_LIGHT);
                }
                stack.popPose();
            }
        });
    }

    /** Cherry petals that blow around you and up. */
    static void petals(Frame frame) {
        float age = frame.age();
        int[] pink = {Model.color("petal"), Model.color("petal_light"), Model.color("petal_dark")};
        bits(frame, false, (stack, to, glow) -> {
            for (int i = 0; i < 46; i++) {
                float life = 90 + 50 * luck(i, 1), t = (age / life + luck(i, 2)) % 1;
                float angle = luck(i, 3) * TURN + t * (5.5f + 2 * luck(i, 4));
                float radius = 9 + 7 * luck(i, 5) + 2.5f * sin(t * 9 + i);
                float y = FEET - t * 36 + 1.5f * sin(age * 0.1 + i);
                // They grow out of nothing and go back to it
                float size = 1.35f * Math.min(1, Math.min(t, 1 - t) * 6) * (0.75f + 0.5f * luck(i, 6));
                Quaternionf turn = new Quaternionf().rotationYXZ(age * 0.07f + i, age * 0.1f * (0.5f + luck(i, 7)) + i, age * 0.05f);
                bit(stack, to, radius * cos(angle), y, radius * sin(angle), turn, size, 0.18f, size, pink[i % 3], -1, frame.light());
                bit(stack, to, radius * cos(angle), y, radius * sin(angle), turn, size * 0.55f, 0.18f, size * 1.6f, pink[i % 3], -1, frame.light());
            }
        });
    }

    /** A ring of golden fire around your feet, with sparks that go up. */
    static void flames(Frame frame) {
        float age = frame.age();
        int[] fire = {Model.color("fire*"), Model.color("fire_mid*"), Model.color("fire_mid*"), Model.color("fire_low*")};
        bits(frame, true, (stack, to, glow) -> {
            for (int i = 0; i < 210; i++) {
                boolean spark = i % 10 == 0;
                float life = spark ? 46 : 16 + 12 * luck(i, 1), t = (age / life + luck(i, 2)) % 1;
                float angle = luck(i, 3) * TURN + age * 0.045f + (spark ? t * 2.4f : t * 0.5f);
                float swell = 1 + 0.25f * sin(angle * 3 - age * 0.12);
                float radius = 13.5f + 2.6f * (luck(i, 4) - 0.5f) * 2 + (spark ? 1 : -2.2f * t);
                float y = FEET - 0.8f - (spark ? 30 * t : 9 * t * t * swell + 3 * t);
                float size = spark ? 0.9f * (1 - t) : 1.7f * (1 - t) * swell * (0.6f + 0.6f * luck(i, 5));
                int color = fire[Math.min(3, (int) (t * 2.6f + luck(i, 6) * 1.3f))];
                bit(stack, to, radius * cos(angle), y, radius * sin(angle), new Quaternionf().rotationY(-angle + t * 2), size, size, size,
                    color, glow ? 0.75f * (1 - t) : -1, Frame.FULL_LIGHT);
            }
        });
    }

    /** Pieces of glass that float around you and catch the light one after the other. */
    static void shards(Frame frame) {
        float age = frame.age();
        int[] glass = {Model.color("glass*"), Model.color("glass_pink*"), Model.color("glass_blue*")};
        int white = Model.color("white*"), rim = Model.color("glass_rim*");
        for (boolean glow : new boolean[] {false, true}) {
            frame.paint(glow ? RenderTypes.eyes(Model.PALETTE) : RenderTypes.entityTranslucent(Model.PALETTE), (pose, to) -> {
                PoseStack stack = from(pose);
                for (int i = 0; i < 26; i++) {
                    float t = (age / (170 + 80 * luck(i, 1)) + luck(i, 2)) % 1;
                    float angle = luck(i, 3) * TURN + age * 0.016f * (0.7f + 0.6f * luck(i, 4));
                    float radius = 12 + 6 * luck(i, 5) + sin(age * 0.05 + i);
                    float x = radius * cos(angle), y = FEET - 1 - t * 33, z = radius * sin(angle);
                    float size = (0.7f + 0.9f * luck(i, 6)) * Math.min(1, Math.min(t, 1 - t) * 6);
                    float shine = (float) Math.pow(Math.max(0, sin(age * 0.08 + i * 2.4)), 14);
                    if (glow) {
                        // A star of light where the sun hits it
                        float big = 4.2f * shine * size;
                        bit(stack, to, x, y, z, new Quaternionf().rotationY(-angle), 0.28f, big, big * 0.12f, white, shine, Frame.FULL_LIGHT);
                        bit(stack, to, x, y, z, new Quaternionf().rotationY(-angle), 0.28f, big * 0.12f, big, white, shine, Frame.FULL_LIGHT);
                        continue;
                    }
                    Quaternionf turn = new Quaternionf().rotationYXZ(age * 0.045f + i, age * 0.03f * (0.5f + luck(i, 7)) + i, 0.4f);
                    bit(stack, to, x, y, z, turn, size * 0.9f, size * 2, size * 0.4f, glass[i % 3], -1, Frame.FULL_LIGHT);
                    bit(stack, to, x, y, z, turn, size * 0.5f, size * 2.9f, size * 0.22f, rim, -1, Frame.FULL_LIGHT);
                }
            });
        }
    }
}
