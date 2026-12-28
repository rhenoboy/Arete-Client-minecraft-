package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Things of soft glass. They have no picture with pixels: every corner has its own color and Minecraft blends between
 * them, and they are worked out anew in every frame, so they move as smoothly as the game runs.
 */
final class Glass {
    static final Identifier PLAIN = texture("plain");
    static final Identifier LIGHT = texture("light");
    static final float TURN = (float) (2 * Math.PI);
    private static final int MILK = 0xFAF7FC;
    private static final int PINK = 0xFF9EBE;
    private static final int ICE = 0xDCE8FF;
    private static final int WHITE = 0xFFFFFF;

    private Glass() {
    }

    static Identifier texture(String name) {
        return Frame.texture("glass/" + name);
    }

    static float sin(double x) {
        return (float) Math.sin(x);
    }

    static float cos(double x) {
        return (float) Math.cos(x);
    }

    static int color(int rgb, float alpha) {
        return Math.clamp((int) (alpha * 255), 0, 255) << 24 | rgb;
    }

    static int mix(int a, int b, float part) {
        float p = Math.clamp(part, 0, 1);
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            out |= Math.round((a >> shift & 255) * (1 - p) + (b >> shift & 255) * p) << shift;
        }
        return out;
    }

    /** From 0 to 1 without a corner at the start and the end. */
    static float soft(float x) {
        float t = Math.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Only the sides that you look at. All of them get their light from above, because glass lets it through. */
    static RenderType type(Identifier texture) {
        return RenderTypes.entityTranslucentCull(texture);
    }

    /** A corner in pixels. */
    private static void corner(PoseStack.Pose pose, VertexConsumer to, Vector3f at, int color, int light) {
        Frame.corner(pose, to, at.x * Frame.PIXEL, at.y * Frame.PIXEL, at.z * Frame.PIXEL, color, 0.5f, 0.5f, light, 0, -1, 0);
    }

    /** Four corners that you see from the side of out. */
    private static void quad(PoseStack.Pose pose, VertexConsumer to, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int start, int end,
                             Vector3f out, int light) {
        quad(pose, to, a, b, c, d, start, end, end, start, out, light);
    }

    /** The same, with a color for each corner. */
    static void quad(PoseStack.Pose pose, VertexConsumer to, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int colorA, int colorB,
                     int colorC, int colorD, Vector3f out, int light) {
        Vector3f way = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
        boolean right = way.dot(out) > 0;
        corner(pose, to, a, colorA, light);
        corner(pose, to, right ? b : d, right ? colorB : colorD, light);
        corner(pose, to, c, colorC, light);
        corner(pose, to, right ? d : b, right ? colorD : colorB, light);
    }

    /** A round thing: rings of corners behind each other, that are joined. */
    private static void skin(PoseStack.Pose pose, VertexConsumer to, Vector3f[][] rings, Vector3f[] middles, int[] colors, int light) {
        for (int i = 0; i + 1 < rings.length; i++) {
            int sides = rings[i].length;
            for (int k = 0; k < sides; k++) {
                int n = (k + 1) % sides;
                Vector3f out = new Vector3f(rings[i][k]).add(rings[i + 1][n]).sub(middles[i]).sub(middles[i + 1]);
                quad(pose, to, rings[i][k], rings[i + 1][k], rings[i + 1][n], rings[i][n], colors[i], colors[i + 1], out, light);
            }
        }
    }

    /** A drop of glass that stands up, thickest a bit above its foot. */
    private static void drop(PoseStack.Pose pose, VertexConsumer to, float wide, float high, float strong, int low, int top, int light) {
        int count = 11, sides = 12;
        Vector3f[][] rings = new Vector3f[count][sides];
        Vector3f[] middles = new Vector3f[count];
        int[] colors = new int[count];
        for (int i = 0; i < count; i++) {
            float part = (float) i / (count - 1), along = 0.5f - 0.5f * cos(Math.PI * part);
            float r = wide * (float) (Math.pow(along, 0.5) * Math.pow(1 - along, 0.85) * 1.83);
            middles[i] = new Vector3f(0, -high * along, 0);
            for (int k = 0; k < sides; k++) {
                rings[i][k] = new Vector3f(r * cos(k * TURN / sides), -high * along, r * sin(k * TURN / sides));
            }
            // Clear in the middle and white at the ends
            colors[i] = color(mix(low, top, along), strong * (0.62f + 0.38f * (float) Math.pow(Math.abs(2 * along - 1), 2)));
        }
        skin(pose, to, rings, middles, colors, light);
    }

    static PoseStack from(PoseStack.Pose pose) {
        PoseStack stack = new PoseStack();
        stack.last().set(pose);
        return stack;
    }

    /** A soft light without an edge, in pixels. It is made of three planes, so it looks round from everywhere. */
    static void light(PoseStack.Pose pose, VertexConsumer to, float x, float y, float z, float size, int color) {
        float s = size * Frame.PIXEL;
        x *= Frame.PIXEL;
        y *= Frame.PIXEL;
        z *= Frame.PIXEL;
        for (int plane = 0; plane < 3; plane++) {
            // Both sides of it, because the game only draws the front of a glow
            for (int i = 0; i < 8; i++) {
                int k = i < 4 ? i : 7 - i;
                float a = k == 0 || k == 1 ? -s : s, b = k == 1 || k == 2 ? s : -s;
                Frame.corner(pose, to, x + (plane == 0 ? 0 : a), y + (plane == 1 ? 0 : b), z + (plane == 0 ? a : plane == 1 ? b : 0), color,
                    a < 0 ? 0 : 1, b < 0 ? 0 : 1, Frame.FULL_LIGHT, 0, -1, 0);
            }
        }
    }

    /** Drops of glass that float around your head like a crown. */
    static void crown(Frame frame) {
        float age = frame.age();
        frame.model().head.translateAndRotate(frame.stack());
        frame.paint(type(PLAIN), (pose, to) -> {
            PoseStack stack = from(pose);
            for (int i = 0; i < 12; i++) {
                boolean big = i % 2 == 0;
                float angle = i * TURN / 12 + age * 0.018f, high = big ? 5.6f : 3.6f;
                stack.pushPose();
                stack.translate(5.5f * sin(angle) * Frame.PIXEL, (-8.3f - 0.35f * sin(age * 0.07 + i * TURN / 6)) * Frame.PIXEL,
                    5.5f * cos(angle) * Frame.PIXEL);
                // They lean out a little
                stack.rotateAround(new Quaternionf().rotationY(angle).rotateX(-0.2f), 0, 0, 0);
                drop(stack.last(), to, big ? 1.15f : 0.85f, high, 0.85f, big ? PINK : MILK, big ? WHITE : PINK, frame.light());
                stack.popPose();
            }
        });
        frame.paint(RenderTypes.eyes(LIGHT), (pose, to) -> {
            for (int i = 0; i < 12; i += 2) {
                float angle = i * TURN / 12 + age * 0.018f, y = -10.2f - 0.35f * sin(age * 0.07 + i * TURN / 6);
                light(pose, to, 5.8f * sin(angle), y, 5.8f * cos(angle), 1.9f,
                    color(PINK, 0.35f + 0.25f * sin(age * 0.09 - i * TURN / 12)));
            }
        });
    }

    /** Drops and soft lights that drift up around you. */
    static void drift(Frame frame) {
        float age = frame.age();
        frame.paint(type(PLAIN), (pose, to) -> {
            PoseStack stack = from(pose);
            for (int i = 0; i < 14; i++) {
                float t = part(i, age), size = (0.55f + 0.4f * luck(i, 6)) * soft(Math.min(t, 1 - t) * 5);
                Vector3f at = place(i, t, age);
                stack.pushPose();
                stack.translate(at.x * Frame.PIXEL, at.y * Frame.PIXEL, at.z * Frame.PIXEL);
                stack.rotateAround(new Quaternionf().rotationYXZ(age * 0.02f + i, 0.35f * sin(age * 0.03 + i), 0.35f * sin(age * 0.025 + i * 2)), 0, 0, 0);
                drop(stack.last(), to, size, size * 3.4f, 0.8f, i % 3 == 0 ? PINK : i % 3 == 1 ? MILK : ICE, WHITE, frame.light());
                stack.popPose();
            }
        });
        frame.paint(RenderTypes.eyes(LIGHT), (pose, to) -> {
            for (int i = 20; i < 44; i++) {
                float t = part(i, age);
                Vector3f at = place(i, t, age);
                float shine = soft(Math.min(t, 1 - t) * 4) * (0.45f + 0.3f * sin(age * 0.06 + i * 2.4));
                light(pose, to, at.x, at.y, at.z, 0.8f + 1.1f * luck(i, 6), color(i % 2 == 0 ? PINK : WHITE, shine));
            }
        });
    }

    /** A number from 0 to 1 that is always the same for the same i. */
    static float luck(int i, int which) {
        float x = sin(i * 12.9898 + which * 78.233) * 43758.547f;
        return x - (float) Math.floor(x);
    }

    private static float part(int i, float age) {
        return (age / (200 + 90 * luck(i, 1)) + luck(i, 2)) % 1;
    }

    private static Vector3f place(int i, float t, float age) {
        float angle = luck(i, 3) * TURN + age * 0.013f * (0.7f + 0.6f * luck(i, 4)), radius = 12 + 5 * luck(i, 5) + sin(age * 0.035 + i);
        return new Vector3f(radius * cos(angle), 23 - t * 32, radius * sin(angle));
    }

    /** Two fish that swim after each other above your head, a white and a pink one. */
    static void koi(Frame frame) {
        float age = frame.age();
        frame.stack().translate(0, -19f * Frame.PIXEL, 0);
        frame.paint(type(PLAIN), (pose, to) -> {
            fish(pose, to, age, 0, MILK, PINK, frame.light());
            fish(pose, to, age + 31, (float) Math.PI, PINK, WHITE, frame.light());
        });
        frame.paint(RenderTypes.eyes(LIGHT), (pose, to) -> {
            for (int i = 0; i < 2; i++) {
                Vector3f heart = spine(age + 31 * i, i * (float) Math.PI, 0.3f);
                light(pose, to, heart.x, heart.y, heart.z, 2.4f, color(PINK, 0.5f + 0.2f * sin(age * 0.12 + i)));
            }
        });
    }

    /** Where the back of the fish is, from its nose (0) to the start of its tail (1). It follows its own way. */
    private static Vector3f spine(float age, float start, float part) {
        float angle = age * 0.05f + start - part * 1.25f;
        float wave = (0.15f + 0.95f * part * part) * sin(age * 0.3 - part * 4.2), radius = 7.6f + wave;
        return new Vector3f(radius * cos(angle), 1.9f * sin(angle * 2 + 0.6), radius * sin(angle));
    }

    private static void fish(PoseStack.Pose pose, VertexConsumer to, float age, float start, int body, int spot, int light) {
        int count = 18, sides = 12;
        Vector3f[][] rings = new Vector3f[count][sides];
        Vector3f[] middles = new Vector3f[count];
        Vector3f[] ups = new Vector3f[count];
        Vector3f[] rights = new Vector3f[count];
        int[] colors = new int[count];
        for (int i = 0; i < count; i++) {
            float part = (float) i / (count - 1);
            middles[i] = spine(age, start, part);
            Vector3f back = spine(age, start, part + 0.02f).sub(spine(age, start, part - 0.02f)).normalize();
            rights[i] = new Vector3f(back).cross(0, -1, 0).normalize();
            ups[i] = new Vector3f(rights[i]).cross(back).normalize();
            float r = 1.5f * (float) (Math.pow(part, 0.45) * Math.pow(1 - part * 0.93f, 0.95)) * 1.35f;
            for (int k = 0; k < sides; k++) {
                float angle = k * TURN / sides;
                rings[i][k] = new Vector3f(middles[i]).fma(r * 0.85f * cos(angle), rights[i]).fma(r * sin(angle), ups[i]);
            }
            float spots = soft(0.5f + 1.6f * sin(part * 11 + 0.8));
            colors[i] = color(mix(body, spot, spots * 0.85f), 0.72f + 0.2f * spots);
        }
        skin(pose, to, rings, middles, colors, light);
        // Eyes
        for (int side = -1; side <= 1; side += 2) {
            Vector3f eye = new Vector3f(middles[3]).fma(side * 0.98f, rights[3]).fma(-0.25f, ups[3]);
            ball(pose, to, eye, 0.3f, color(0x6A5468, 0.95f), light);
        }
        float flap = sin(age * 0.16);
        // Fins like silk: strong at the body and gone at the end
        for (int side = -1; side <= 1; side += 2) {
            fin(pose, to, middles[5], new Vector3f(rights[5]).mul(side), back(middles, 5), ups[5], 3.6f, 2.4f, 0.35f + 0.35f * flap, spot, light, age);
            fin(pose, to, middles[11], new Vector3f(rights[11]).mul(side), back(middles, 11), ups[11], 1.9f, 1.6f, 0.4f - 0.3f * flap, spot, light, age);
        }
        fin(pose, to, middles[6], ups[6], back(middles, 6), rights[6], 2.9f, 3.4f, 0.12f * flap, WHITE, light, age);
        int end = count - 1;
        for (int side = -1; side <= 1; side += 2) {
            tail(pose, to, age, start, middles[end], ups[end], rights[end], side, spot, light);
        }
    }

    private static Vector3f back(Vector3f[] middles, int i) {
        return new Vector3f(middles[i + 1]).sub(middles[i - 1]).normalize();
    }

    private static void ball(PoseStack.Pose pose, VertexConsumer to, Vector3f at, float r, int color, int light) {
        int count = 6, sides = 8;
        Vector3f[][] rings = new Vector3f[count][sides];
        Vector3f[] middles = new Vector3f[count];
        int[] colors = new int[count];
        for (int i = 0; i < count; i++) {
            float a = (float) Math.PI * i / (count - 1);
            middles[i] = at;
            colors[i] = color;
            for (int k = 0; k < sides; k++) {
                rings[i][k] = new Vector3f(at).add(r * sin(a) * cos(k * TURN / sides), r * cos(a), r * sin(a) * sin(k * TURN / sides));
            }
        }
        skin(pose, to, rings, middles, colors, light);
    }

    /** A soft fin from the body outwards. lift: how much it bends to the side of `up`. */
    private static void fin(PoseStack.Pose pose, VertexConsumer to, Vector3f from, Vector3f out, Vector3f back, Vector3f up, float far,
                            float wide, float lift, int color, int light, float age) {
        int across = 8, along = 5;
        Vector3f[][] grid = new Vector3f[along + 1][across + 1];
        for (int i = 0; i <= along; i++) {
            float a = (float) i / along;
            for (int k = 0; k <= across; k++) {
                float b = (float) k / across, round = (float) Math.sqrt(Math.max(0, 1 - Math.pow(2 * b - 1, 2)));
                float reach = 0.7f + (far - 0.7f) * a * (0.35f + 0.65f * round);
                grid[i][k] = new Vector3f(from).fma(reach, out).fma((b - 0.3f) * wide * (0.45f + 0.55f * a) + a * a * 1.1f, back)
                    .fma(lift * a * a * far + 0.18f * a * sin(age * 0.2 - b * 4), up);
            }
        }
        sheet(pose, to, grid, up, color, light);
    }

    /** One half of the tail. It keeps following the way of the fish. */
    private static void tail(PoseStack.Pose pose, VertexConsumer to, float age, float start, Vector3f from, Vector3f up, Vector3f right,
                             int side, int color, int light) {
        int along = 8, across = 5;
        Vector3f[][] grid = new Vector3f[along + 1][across + 1];
        for (int i = 0; i <= along; i++) {
            float a = (float) i / along;
            Vector3f middle = spine(age, start, 1 + a * 0.55f);
            // The first bit joins the body
            middle.lerp(from, 1 - Math.min(1, a * 6));
            for (int k = 0; k <= across; k++) {
                float b = (float) k / across;
                grid[i][k] = new Vector3f(middle).fma(side * (0.05f + a * (0.35f + 2.5f * b) * (1.1f - 0.25f * a)), up)
                    .fma(0.3f * a * sin(age * 0.24 - a * 3 + b * 2 * side), right);
            }
        }
        sheet(pose, to, grid, right, color, light);
    }

    /** A thin cloth that is clear at its end. */
    private static void sheet(PoseStack.Pose pose, VertexConsumer to, Vector3f[][] grid, Vector3f way, int color, int light) {
        int along = grid.length - 1, across = grid[0].length - 1;
        Vector3f other = new Vector3f(way).negate();
        for (int i = 0; i < along; i++) {
            int near = color(mix(color, WHITE, (float) i / along * 0.6f), 0.8f - 0.55f * i / along);
            int far = color(mix(color, WHITE, (float) (i + 1) / along * 0.6f), 0.8f - 0.55f * (i + 1) / along);
            for (int k = 0; k < across; k++) {
                quad(pose, to, grid[i][k], grid[i + 1][k], grid[i + 1][k + 1], grid[i][k + 1], near, far, way, light);
                quad(pose, to, grid[i][k], grid[i + 1][k], grid[i + 1][k + 1], grid[i][k + 1], near, far, other, light);
            }
        }
    }
}
