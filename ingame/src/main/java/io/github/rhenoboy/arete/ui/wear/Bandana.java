package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** A band around the head with two loose ends. It has the same moving picture as the cape with its name. */
final class Bandana implements Piece.Drawer {
    /** Just outside the hat of a skin. */
    private static final float OUT = 4.75f * Frame.PIXEL;
    private static final float TOP = -6.9f * Frame.PIXEL;
    private static final float HIGH = 2.3f * Frame.PIXEL;
    private static final int PIECES = 7;
    /** The part of the picture that it shows, 0 is the top and 1 the bottom. */
    private static final float FROM = 0.02f;
    private static final float TO = 0.2f;

    private final Identifier texture;
    private final Identifier glow;

    Bandana(String name) {
        this.texture = Cape.pattern(name);
        this.glow = Cape.pattern(name + "_glow");
    }

    @Override
    public void draw(Frame frame) {
        frame.model().head.translateAndRotate(frame.stack());
        float age = frame.age(), wind = 0.25f + 0.75f * Math.min(1, frame.walk() + frame.look().air);
        // Both loose ends: left and right, and every joint of them
        float[][][] ends = new float[2][PIECES + 1][3];
        for (int end = 0; end < 2; end++) {
            float side = end == 0 ? -1 : 1, x = side * 0.7f, y = 1.1f, z = 0;
            for (int i = 0; i <= PIECES; i++) {
                float wave = (float) Math.sin(age * (0.11 + 0.2 * wind) - i * 0.75 + end * 1.3);
                float angle = 0.2f + 0.85f * (wind - 0.25f) + (0.1f + 0.16f * wind) * wave;
                ends[end][i] = new float[] {x * Frame.PIXEL, TOP + y * Frame.PIXEL, OUT + z * Frame.PIXEL};
                y += 1.05f * (float) Math.cos(angle);
                z += 1.05f * (float) Math.sin(angle);
                x += side * (0.2f + 0.06f * wave);
            }
        }
        int now = Cape.now(age);
        frame.paint(RenderTypes.entityCutout(this.texture), (pose, to) -> band(pose, to, ends, now, frame.light()));
        frame.paint(RenderTypes.eyes(this.glow), (pose, to) -> band(pose, to, ends, now, Frame.FULL_LIGHT));
    }

    private static void band(PoseStack.Pose pose, VertexConsumer to, float[][][] ends, int now, int light) {
        float v0 = Cape.v(now, FROM), v1 = Cape.v(now, TO);
        // Front, left, back, right. Around the corner the picture goes back, so there is never a seam
        float[][] corners = {{-OUT, -OUT}, {OUT, -OUT}, {OUT, OUT}, {-OUT, OUT}};
        for (int i = 0; i < 4; i++) {
            float[] a = corners[i], b = corners[(i + 1) % 4];
            float ua = Cape.u(now, i % 2), ub = Cape.u(now, 1 - i % 2);
            float nx = i == 1 ? 1 : i == 3 ? -1 : 0, nz = i == 0 ? -1 : i == 2 ? 1 : 0;
            Frame.corner(pose, to, a[0], TOP, a[1], -1, ua, v0, light, nx, 0, nz);
            Frame.corner(pose, to, a[0], TOP + HIGH, a[1], -1, ua, v1, light, nx, 0, nz);
            Frame.corner(pose, to, b[0], TOP + HIGH, b[1], -1, ub, v1, light, nx, 0, nz);
            Frame.corner(pose, to, b[0], TOP, b[1], -1, ub, v0, light, nx, 0, nz);
        }
        for (float[][] end : ends) {
            float side = Math.signum(end[0][0]), wide = 1.5f * Frame.PIXEL;
            for (int i = 0; i < PIECES; i++) {
                float[] a = end[i], b = end[i + 1];
                float u0 = Cape.u(now, side < 0 ? 0.1f : 0.6f), u1 = Cape.u(now, side < 0 ? 0.4f : 0.9f);
                float w0 = Cape.v(now, 0.05f + 0.07f * i), w1 = Cape.v(now, 0.05f + 0.07f * (i + 1));
                Frame.corner(pose, to, a[0], a[1], a[2], -1, u0, w0, light, 0, 0, 1);
                Frame.corner(pose, to, b[0], b[1], b[2], -1, u0, w1, light, 0, 0, 1);
                Frame.corner(pose, to, b[0] + side * wide, b[1], b[2], -1, u1, w1, light, 0, 0, 1);
                Frame.corner(pose, to, a[0] + side * wide, a[1], a[2], -1, u1, w0, light, 0, 0, 1);
            }
        }
        // The knot
        float k = 1.1f * Frame.PIXEL, y0 = TOP + 0.3f * Frame.PIXEL, y1 = TOP + 2f * Frame.PIXEL, z = OUT + 0.7f * Frame.PIXEL;
        float u0 = Cape.u(now, 0.4f), u1 = Cape.u(now, 0.6f);
        Frame.corner(pose, to, -k, y0, z, -1, u0, v0, light, 0, 0, 1);
        Frame.corner(pose, to, k, y0, z, -1, u1, v0, light, 0, 0, 1);
        Frame.corner(pose, to, k, y1, z, -1, u1, v1, light, 0, 0, 1);
        Frame.corner(pose, to, -k, y1, z, -1, u0, v1, light, 0, 0, 1);
        for (int side = -1; side <= 1; side += 2) {
            Frame.corner(pose, to, side * k, y0, z, -1, u0, v0, light, side, 0, 0);
            Frame.corner(pose, to, side * k, y1, z, -1, u0, v1, light, side, 0, 0);
            Frame.corner(pose, to, side * k, y1, OUT, -1, u1, v1, light, side, 0, 0);
            Frame.corner(pose, to, side * k, y0, OUT, -1, u1, v0, light, side, 0, 0);
        }
    }
}
