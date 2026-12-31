package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;

/** A cape of soft cloth with a moving picture on it, see {@code wear/capes.py}. */
final class Cape implements Piece.Drawer {
    private static final int ROWS = 16;
    private static final float WIDE = 10 * Frame.PIXEL;
    private static final float THICK = 0.6f * Frame.PIXEL;
    private static final int FRAMES = 32;
    private static final int ACROSS = 8;
    private static final int DOWN = FRAMES / ACROSS;
    private static final float TICKS = 2;
    private static final int INSIDE = 0xFF6E6A78;

    private final Identifier texture;
    private final Identifier glow;

    /** One fine still picture and light that glides over it, see {@code wear/glass.py} and {@code wear/dragon.py}. */
    private final boolean smooth;

    private Cape(Identifier texture, Identifier glow) {
        this.texture = texture;
        this.glow = glow;
        this.smooth = true;
    }

    static Cape smooth(String name) {
        return new Cape(Glass.texture(name), Glass.texture(name + "_glow"));
    }

    Cape(String name) {
        this.smooth = false;
        this.texture = pattern(name);
        this.glow = pattern(name + "_glow");
    }

    static Identifier pattern(String name) {
        return Frame.texture("capes/" + name);
    }

    static float u(int frame, float part) {
        return (frame % ACROSS + 0.001f + part * 0.998f) / ACROSS;
    }

    static float v(int frame, float part) {
        return (frame / ACROSS + 0.001f + part * 0.998f) / DOWN;
    }

    static int now(float age) {
        return Math.floorMod((int) (age / TICKS), FRAMES);
    }

    @Override
    public void draw(Frame frame) {
        var state = frame.state();
        frame.model().body.translateAndRotate(frame.stack());
        frame.stack().translate(0, 0.1f * Frame.PIXEL, (state.chestEquipment.isEmpty() ? 2.1f : 3.2f) * Frame.PIXEL);
        frame.stack().rotateAround(new Quaternionf().rotationY((float) Math.toRadians(state.capeLean2 / 2)), 0, 0, 0);
        float age = frame.age();
        // How far it stands out: as Minecraft does it, but the end follows later than the top
        float out = (float) Math.toRadians(5 + state.capeLean / 2 + Math.max(0, state.capeFlap));
        float lively = 0.05f + 0.16f * Math.min(1, state.capeLean / 60) + 0.1f * frame.look().air;
        float[] y = new float[ROWS + 1], z = new float[ROWS + 1], cos = new float[ROWS + 1], sin = new float[ROWS + 1];
        for (int i = 0; i <= ROWS; i++) {
            float part = (float) i / ROWS;
            float angle = out * (0.75f + 0.35f * part) + lively * (0.4f + part) * (float) Math.sin(age * (0.09 + lively) - part * 4.2);
            angle = Math.clamp(angle, 0.02f, 2.4f);
            cos[i] = (float) Math.cos(angle);
            sin[i] = (float) Math.sin(angle);
            if (i > 0) {
                y[i] = y[i - 1] + Frame.PIXEL * (cos[i] + cos[i - 1]) / 2;
                z[i] = z[i - 1] + Frame.PIXEL * (sin[i] + sin[i - 1]) / 2;
            }
        }
        if (this.smooth) {
            float[] shine = new float[ROWS + 1];
            for (int i = 0; i <= ROWS; i++) {
                shine[i] = 0.2f + 0.8f * OtherSkin.streak(age, i * 1.1f);
            }
            frame.paint(Glass.type(this.texture), (pose, to) -> pane(pose, to, y, z, cos, sin, frame.light(), null));
            frame.paint(RenderTypes.eyes(this.glow), (pose, to) -> pane(pose, to, y, z, cos, sin, Frame.FULL_LIGHT, shine));
            return;
        }
        int now = now(age);
        frame.paint(RenderTypes.entityCutout(this.texture), (pose, to) -> cloth(pose, to, y, z, cos, sin, now, frame.light(), false));
        frame.paint(RenderTypes.eyes(this.glow), (pose, to) -> cloth(pose, to, y, z, cos, sin, now, Frame.FULL_LIGHT, true));
    }

    /** One thin sheet without edges. shine: how much light every row gives. */
    private static void pane(PoseStack.Pose pose, VertexConsumer to, float[] y, float[] z, float[] cos, float[] sin, int light, float[] shine) {
        float x = WIDE / 2;
        for (int i = 0; i < ROWS; i++) {
            // Both sides
            for (int k = 0; k < 8; k++) {
                int c = k < 4 ? k : 7 - k, row = c < 2 ? i : i + 1;
                boolean left = c == 0 || c == 3;
                Frame.corner(pose, to, left ? -x : x, y[row] - sin[row] * THICK, z[row] + cos[row] * THICK,
                    shine == null ? -1 : Frame.glow(shine[row]), left ? 0 : 1, (float) row / ROWS, light, 0, -1, 0);
            }
        }
    }

    private static void cloth(PoseStack.Pose pose, VertexConsumer to, float[] y, float[] z, float[] cos, float[] sin, int now, int light,
                              boolean glow) {
        float x = WIDE / 2, edge = 0.012f;
        for (int i = 0; i < ROWS; i++) {
            int k = i + 1;
            float v0 = v(now, (float) i / ROWS), v1 = v(now, (float) k / ROWS), u0 = u(now, 0), u1 = u(now, 1);
            // Behind the cloth: away from it is up and to the back
            float yi = y[i] - sin[i] * THICK, zi = z[i] + cos[i] * THICK, yk = y[k] - sin[k] * THICK, zk = z[k] + cos[k] * THICK;
            Frame.corner(pose, to, -x, yi, zi, -1, u0, v0, light, 0, -sin[i], cos[i]);
            Frame.corner(pose, to, x, yi, zi, -1, u1, v0, light, 0, -sin[i], cos[i]);
            Frame.corner(pose, to, x, yk, zk, -1, u1, v1, light, 0, -sin[k], cos[k]);
            Frame.corner(pose, to, -x, yk, zk, -1, u0, v1, light, 0, -sin[k], cos[k]);
            if (glow) {
                continue;
            }
            Frame.corner(pose, to, x, y[i], z[i], INSIDE, u1, v0, light, 0, sin[i], -cos[i]);
            Frame.corner(pose, to, -x, y[i], z[i], INSIDE, u0, v0, light, 0, sin[i], -cos[i]);
            Frame.corner(pose, to, -x, y[k], z[k], INSIDE, u0, v1, light, 0, sin[k], -cos[k]);
            Frame.corner(pose, to, x, y[k], z[k], INSIDE, u1, v1, light, 0, sin[k], -cos[k]);
            for (int side = -1; side <= 1; side += 2) {
                float at = side * x, u = u(now, side < 0 ? 0 : 1 - edge), w = u(now, side < 0 ? edge : 1);
                Frame.corner(pose, to, at, y[i], z[i], -1, u, v0, light, side, 0, 0);
                Frame.corner(pose, to, at, yi, zi, -1, w, v0, light, side, 0, 0);
                Frame.corner(pose, to, at, yk, zk, -1, w, v1, light, side, 0, 0);
                Frame.corner(pose, to, at, y[k], z[k], -1, u, v1, light, side, 0, 0);
            }
            if (i == 0 || k == ROWS) {
                int e = i == 0 ? 0 : ROWS;
                float ye = y[e] - sin[e] * THICK, ze = z[e] + cos[e] * THICK, v = v(now, e == 0 ? 0 : 1 - edge), w = v(now, e == 0 ? edge : 1);
                float up = e == 0 ? -1 : 1;
                Frame.corner(pose, to, -x, y[e], z[e], -1, u0, v, light, 0, up, 0);
                Frame.corner(pose, to, x, y[e], z[e], -1, u1, v, light, 0, up, 0);
                Frame.corner(pose, to, x, ye, ze, -1, u1, w, light, 0, up, 0);
                Frame.corner(pose, to, -x, ye, ze, -1, u0, w, light, 0, up, 0);
            }
        }
    }
}
