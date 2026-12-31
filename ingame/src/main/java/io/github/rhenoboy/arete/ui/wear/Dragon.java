package io.github.rhenoboy.arete.ui.wear;

import static io.github.rhenoboy.arete.ui.wear.Glass.color;
import static io.github.rhenoboy.arete.ui.wear.Glass.cos;
import static io.github.rhenoboy.arete.ui.wear.Glass.luck;
import static io.github.rhenoboy.arete.ui.wear.Glass.mix;
import static io.github.rhenoboy.arete.ui.wear.Glass.sin;
import static io.github.rhenoboy.arete.ui.wear.Glass.soft;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Horns, fire and a small dragon. Round and smooth like {@link Glass}, but not clear. In pixels, y goes down and z to the back. */
final class Dragon {
    private static final int NIGHT = 0x2A1D30;
    private static final int PLUM = 0x5C2438;
    private static final int BLOOD = 0xB02A30;
    private static final int EMBER = 0xFF7024;
    private static final int GOLD = 0xFFCE68;
    private static final int SIDES = 10;

    private Dragon() {
    }

    /** The color of a place on something round. part: how far along (0 to 1). up: 1 on top and -1 below. */
    private interface Paint {
        int at(float part, float up);
    }

    /** Lighter above and darker below, because the light of the game is the same on all sides here. */
    private static int shade(int rgb, float up) {
        return up > 0 ? mix(rgb, 0xFFE2D8, up * up * 0.28f) : mix(rgb, 0x120A16, -up * 0.45f);
    }

    /** Something round along a line of points, as thick as `thick` says. */
    private static void tube(PoseStack.Pose pose, VertexConsumer to, Vector3f[] line, float[] thick, Paint paint, int light) {
        int count = line.length;
        Vector3f[][] rings = new Vector3f[count][SIDES];
        int[][] colors = new int[count][SIDES];
        Vector3f across = new Vector3f(1, 0, 0);
        for (int i = 0; i < count; i++) {
            Vector3f way = new Vector3f(line[Math.min(count - 1, i + 1)]).sub(line[Math.max(0, i - 1)]).normalize();
            // Turns along with the line, so that it is never twisted
            across.fma(-across.dot(way), way).normalize();
            Vector3f other = new Vector3f(way).cross(across);
            for (int k = 0; k < SIDES; k++) {
                float angle = k * Glass.TURN / SIDES;
                Vector3f out = new Vector3f(across).mul(cos(angle)).fma(sin(angle), other);
                rings[i][k] = new Vector3f(line[i]).fma(thick[i], out);
                colors[i][k] = color(paint.at((float) i / (count - 1), -out.y), 1);
            }
        }
        for (int i = 0; i + 1 < count; i++) {
            for (int k = 0; k < SIDES; k++) {
                int n = (k + 1) % SIDES;
                Vector3f out = new Vector3f(rings[i][k]).add(rings[i + 1][n]).sub(line[i]).sub(line[i + 1]);
                Glass.quad(pose, to, rings[i][k], rings[i + 1][k], rings[i + 1][n], rings[i][n], colors[i][k], colors[i + 1][k], colors[i + 1][n],
                    colors[i][n], out, light);
            }
        }
    }

    /** An egg shape. */
    private static void egg(PoseStack.Pose pose, VertexConsumer to, float x, float y, float z, float wide, float high, float deep, Paint paint,
                            int light) {
        int count = 9;
        Vector3f[][] rings = new Vector3f[count][12];
        int[][] colors = new int[count][12];
        for (int i = 0; i < count; i++) {
            float a = (float) Math.PI * i / (count - 1);
            for (int k = 0; k < 12; k++) {
                float b = k * Glass.TURN / 12, up = sin(a) * sin(b);
                rings[i][k] = new Vector3f(x + wide * sin(a) * cos(b), y - high * up, z - deep * cos(a));
                colors[i][k] = color(paint.at((float) i / (count - 1), up), 1);
            }
        }
        Vector3f middle = new Vector3f(x, y, z);
        for (int i = 0; i + 1 < count; i++) {
            for (int k = 0; k < 12; k++) {
                int n = (k + 1) % 12;
                Vector3f out = new Vector3f(rings[i][k]).add(rings[i + 1][n]).mul(0.5f).sub(middle);
                Glass.quad(pose, to, rings[i][k], rings[i + 1][k], rings[i + 1][n], rings[i][n], colors[i][k], colors[i + 1][k], colors[i + 1][n],
                    colors[i][n], out, light);
            }
        }
    }

    private static Vector3f[] curve(Vector3f a, Vector3f b, Vector3f c, int count) {
        Vector3f[] line = new Vector3f[count];
        for (int i = 0; i < count; i++) {
            float t = (float) i / (count - 1);
            line[i] = new Vector3f(a).mul((1 - t) * (1 - t)).fma(2 * t * (1 - t), b).fma(t * t, c);
        }
        return line;
    }

    /** Two big horns with ridges and glowing ends, two small ones, and spikes in the middle. */
    static void horns(Frame frame) {
        float age = frame.age(), heat = 0.5f + 0.5f * sin(age * 0.08);
        frame.model().head.translateAndRotate(frame.stack());
        frame.paint(Glass.type(Glass.PLAIN), (pose, to) -> {
            for (int side = -1; side <= 1; side += 2) {
                horn(pose, to, curve(new Vector3f(side * 3.1f, -7.6f, -1.5f), new Vector3f(side * 9.4f, -9.5f, 1.5f), new Vector3f(side * 5.4f, -17.5f, 1), 30),
                    1.45f, heat, frame.light());
                horn(pose, to, curve(new Vector3f(side * 4, -4.4f, 0.6f), new Vector3f(side * 7, -4.2f, 2.4f), new Vector3f(side * 6.6f, -7.2f, 5), 16),
                    0.75f, heat, frame.light());
            }
            for (int i = 0; i < 4; i++) {
                float z = -3 + i * 2.3f, high = 2.6f - Math.abs(i - 1) * 0.5f;
                horn(pose, to, curve(new Vector3f(0, -8, z), new Vector3f(0, -8.6f - high * 0.6f, z), new Vector3f(0, -8.4f - high, z + 1.6f), 10), 0.62f, heat,
                    frame.light());
            }
        });
        frame.paint(RenderTypes.eyes(Glass.LIGHT), (pose, to) -> {
            for (int side = -1; side <= 1; side += 2) {
                Glass.light(pose, to, side * 5.5f, -17, 1, 2.6f, color(EMBER, 0.45f + 0.35f * heat));
            }
        });
    }

    private static void horn(PoseStack.Pose pose, VertexConsumer to, Vector3f[] line, float wide, float heat, int light) {
        float[] thick = new float[line.length];
        for (int i = 0; i < thick.length; i++) {
            float part = (float) i / (thick.length - 1);
            thick[i] = wide * (float) Math.pow(1 - part, 0.75) * (1 + (part < 0.7f ? 0.07f * (i % 3 - 1) : 0));
        }
        tube(pose, to, line, thick, (part, up) -> {
            int base = mix(shade(mix(NIGHT, PLUM, part * 0.8f), up), EMBER, soft((part - 0.5f) / 0.4f));
            return mix(base, GOLD, soft((part - 0.78f) / 0.22f) * (0.5f + 0.5f * heat));
        }, light);
    }

    /** Fire around your feet that licks up, with sparks. */
    static void fire(Frame frame) {
        float age = frame.age();
        frame.paint(RenderTypes.eyes(Glass.LIGHT), (pose, to) -> {
            for (int i = 0; i < 96; i++) {
                float t = (age / (17 + 13 * luck(i, 1)) + luck(i, 2)) % 1;
                float angle = luck(i, 3) * Glass.TURN + age * 0.03f + t * 0.7f;
                // Tongues of fire that go around: here high and there low
                float high = 7 + 5 * sin(angle * 3 - age * 0.09) + 2.5f * sin(angle * 5 + age * 0.13);
                float radius = 13 + 1.8f * (luck(i, 4) * 2 - 1) - 2.4f * t;
                float size = (3.3f * (1 - t) + 0.5f) * soft(t * 7) * (0.75f + 0.5f * luck(i, 5));
                int rgb = t < 0.35f ? mix(GOLD, EMBER, t / 0.35f) : mix(EMBER, BLOOD, (t - 0.35f) / 0.65f);
                Glass.light(pose, to, radius * cos(angle), 23.4f - high * t, radius * sin(angle), size, color(rgb, 0.75f * (1 - t * t)));
            }
            for (int i = 100; i < 122; i++) {
                float t = (age / (50 + 40 * luck(i, 1)) + luck(i, 2)) % 1, angle = luck(i, 3) * Glass.TURN + age * 0.02f + t * 2.5f;
                float radius = 11 + 4 * luck(i, 4) + 1.5f * sin(age * 0.08 + i);
                Glass.light(pose, to, radius * cos(angle), 22 - 32 * t, radius * sin(angle), 0.85f * (1 - t) + 0.25f, color(GOLD, soft((1 - t) * 3)));
            }
        });
    }

    /** A small dragon that flies next to your head, looks around and sometimes breathes fire. */
    static void baby(Frame frame) {
        float age = frame.age(), beat = age * 0.55f, flap = sin(beat);
        float look = 0.55f * sin(age * 0.031) + 0.25f * sin(age * 0.073), nod = 0.12f * sin(age * 0.05);
        // Once in a while a breath of fire
        float breath = (age % 130) / 26, open = breath < 1 ? soft(breath * 6) * soft((1 - breath) * 4) : 0;
        PoseStack stack = frame.stack();
        stack.translate((12.5f + 0.8f * sin(age * 0.04)) * Frame.PIXEL, (-6.5f + 0.9f * sin(age * 0.07) - 0.5f * flap) * Frame.PIXEL,
            (-3 + 0.7f * sin(age * 0.05 + 1)) * Frame.PIXEL);
        stack.rotateAround(new Quaternionf().rotationYXZ(0.25f * sin(age * 0.03 + 2), 0.18f, 0.08f * sin(age * 0.04)), 0, 0, 0);
        frame.paint(Glass.type(Glass.PLAIN), (pose, to) -> {
            int light = frame.light();
            // From the neck to the end of the tail
            Vector3f[] back = new Vector3f[26];
            float[] thick = new float[26];
            for (int i = 0; i < 26; i++) {
                float part = i / 25f, tail = Math.max(0, part - 0.42f) / 0.58f;
                back[i] = new Vector3f(1.7f * tail * sin(age * 0.11 - tail * 3), -1.9f + 2.6f * soft(part / 0.42f) + 1.3f * tail - 2.6f * tail * tail,
                    -1.5f + part * 9.5f);
                thick[i] = part < 0.42f ? 0.95f + 0.75f * sin(Math.PI * part / 0.5) : 1.4f * (float) Math.pow(1 - tail, 0.8) + 0.12f;
            }
            Paint scales = (part, up) -> up < -0.35f ? shade(mix(0xE8925A, BLOOD, part), up * 0.4f) : shade(mix(BLOOD, PLUM, part), up);
            tube(pose, to, back, thick, scales, light);
            // The end of the tail, and spikes on the back
            Vector3f end = back[25];
            egg(pose, to, end.x, end.y, end.z + 0.5f, 0.95f, 0.22f, 1.2f, (part, up) -> mix(EMBER, GOLD, part), light);
            for (int i = 2; i < 20; i += 3) {
                Vector3f at = back[i];
                float high = 0.9f * (1 - i / 30f), top = at.y - thick[i];
                tube(pose, to, curve(new Vector3f(at.x, top + 0.3f, at.z), new Vector3f(at.x, top - high * 0.6f, at.z), new Vector3f(at.x, top - high, at.z + 0.7f), 5),
                    new float[] {0.42f, 0.34f, 0.24f, 0.13f, 0}, (part, up) -> mix(EMBER, GOLD, part), light);
            }
            for (int side = -1; side <= 1; side += 2) {
                egg(pose, to, side * 1.35f, 1.7f, 0.1f, 0.5f, 0.85f, 0.55f, (part, up) -> shade(BLOOD, up), light);
                egg(pose, to, side * 1.35f, 1.6f, 2.5f, 0.65f, 0.95f, 0.75f, (part, up) -> shade(BLOOD, up), light);
                egg(pose, to, side * 1.35f, 2.4f, -0.25f, 0.42f, 0.25f, 0.6f, (part, up) -> shade(PLUM, up), light);
                egg(pose, to, side * 1.35f, 2.4f, 2.1f, 0.5f, 0.28f, 0.75f, (part, up) -> shade(PLUM, up), light);
                wing(pose, to, side, beat, light);
            }
            // The head turns on the neck
            PoseStack.Pose head = head(pose, look, nod);
            egg(head, to, 0, -1.1f, -0.6f, 1.95f, 1.7f, 1.85f, (part, up) -> shade(BLOOD, up), light);
            egg(head, to, 0, -0.55f, -2.3f, 1.2f, 0.78f, 1.25f, (part, up) -> shade(mix(0xD0483C, BLOOD, part), up), light);
            egg(head, to, 0, 0.1f + 0.6f * open, -1.9f + 0.2f * open, 0.95f, 0.35f, 1.15f, (part, up) -> shade(0xE8925A, up * 0.5f), light);
            for (int side = -1; side <= 1; side += 2) {
                egg(head, to, side * 1.35f, -1.35f, -1.75f, 0.62f, 0.74f, 0.55f, (part, up) -> mix(GOLD, 0xFFF3CF, up), light);
                egg(head, to, side * 1.47f, -1.32f, -2.12f, 0.3f, 0.52f, 0.26f, (part, up) -> 0x241018, light);
                egg(head, to, side * 1.36f, -1.6f, -2.33f, 0.14f, 0.16f, 0.12f, (part, up) -> 0xFFFFFF, light);
                egg(head, to, side * 0.45f, -0.95f, -3.3f, 0.15f, 0.12f, 0.15f, (part, up) -> NIGHT, light);
                horn(head, to, curve(new Vector3f(side * 1, -2.3f, 0), new Vector3f(side * 1.7f, -3.6f, 0.4f), new Vector3f(side * 1.5f, -4.3f, 1.9f), 12), 0.5f, 0.6f,
                    light);
                tube(head, to, curve(new Vector3f(side * 1.7f, -1, 0.3f), new Vector3f(side * 2.6f, -1.3f, 0.8f), new Vector3f(side * 3.1f, -1.9f, 1.7f), 7),
                    new float[] {0.4f, 0.55f, 0.55f, 0.45f, 0.32f, 0.16f, 0}, (part, up) -> shade(mix(PLUM, EMBER, part), up), light);
            }
        });
        frame.paint(RenderTypes.eyes(Glass.LIGHT), (pose, to) -> {
            PoseStack.Pose head = head(pose, look, nod);
            for (int i = 0; i < 16 && open > 0; i++) {
                float t = (age / 13 + i / 16f) % 1;
                int rgb = t < 0.4f ? mix(0xFFF0C0, GOLD, t / 0.4f) : mix(GOLD, EMBER, (t - 0.4f) / 0.6f);
                Glass.light(head, to, 0.9f * t * sin(i * 2.4 + age * 0.2), -0.1f + 0.9f * t * cos(i * 2.4), -3.3f - 6.5f * t, 0.5f + 1.9f * t,
                    color(rgb, open * (1 - t) * 0.9f));
            }
            for (int side = -1; side <= 1; side += 2) {
                Glass.light(head, to, side * 1.45f, -1.35f, -2, 1.1f, color(GOLD, 0.25f + 0.1f * sin(age * 0.09)));
            }
        });
    }

    private static PoseStack.Pose head(PoseStack.Pose body, float look, float nod) {
        PoseStack stack = Glass.from(body);
        stack.translate(0, -2.1f * Frame.PIXEL, -1.6f * Frame.PIXEL);
        stack.rotateAround(new Quaternionf().rotationYXZ(look, nod - 0.1f, look * 0.25f), 0, 0, 0);
        return stack.last();
    }

    /** One wing: an arm and four fingers with skin between them. The end of it follows the beat a bit later. */
    private static void wing(PoseStack.Pose pose, VertexConsumer to, int side, float beat, int light) {
        int across = 12, along = 6;
        Vector3f from = new Vector3f(side * 0.9f, -1.5f, 0.4f);
        Vector3f[][] grid = new Vector3f[along + 1][across + 1];
        for (int k = 0; k <= across; k++) {
            // From the front finger to the last one at the body
            float turn = (float) k / across, angle = 0.15f + 1.75f * turn;
            float scallop = 1 - 0.2f * Math.abs(sin(turn * 4 * Math.PI));
            float reach = (6.4f - 2.6f * turn) * scallop;
            for (int i = 0; i <= along; i++) {
                float a = (float) i / along, r = reach * a, x = r * cos(angle * a + (1 - a) * angle * 0.8f), z = r * sin(angle);
                float lift = 0.25f + 0.75f * sin(beat - a * 0.9) + 0.12f * a;
                grid[i][k] = new Vector3f(from).add(side * x * cos(lift * 0.75), -x * sin(lift) - 0.35f * a, z - 0.8f * a * cos(angle));
            }
        }
        for (int i = 0; i < along; i++) {
            for (int k = 0; k < across; k++) {
                int near = color(mix(PLUM, 0xE0502C, (float) i / along), 1), far = color(mix(PLUM, 0xF07A34, (i + 1f) / along), 1);
                Vector3f way = new Vector3f(grid[i + 1][k]).sub(grid[i][k + 1]).cross(new Vector3f(grid[i + 1][k + 1]).sub(grid[i][k]));
                for (int s = -1; s <= 1; s += 2) {
                    Glass.quad(pose, to, grid[i][k], grid[i + 1][k], grid[i + 1][k + 1], grid[i][k + 1], near, far, far, near, new Vector3f(way).mul(s), light);
                }
            }
        }
        for (int k = 0; k <= across; k += 3) {
            Vector3f[] line = new Vector3f[along + 1];
            float[] thick = new float[along + 1];
            for (int i = 0; i <= along; i++) {
                line[i] = grid[i][k];
                thick[i] = (k == 0 ? 0.36f : 0.2f) * (1 - 0.75f * i / along);
            }
            tube(pose, to, line, thick, (part, u) -> shade(PLUM, u), light);
        }
    }
}
