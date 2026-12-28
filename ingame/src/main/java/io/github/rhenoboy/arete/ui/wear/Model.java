package io.github.rhenoboy.arete.ui.wear;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;

/** Something made of boxes with parts that move. The boxes are in {@code models.json}, made by {@code wear/models.py}. */
final class Model implements Piece.Drawer {
    static final Identifier PALETTE = Frame.texture("palette");
    private static final int ACROSS = 8;
    /** One box can be bigger than its field of color. Then the pixels on it are bigger too. */
    private static final float CELL = 8;
    private static Shapes shapes;

    private final String name;
    private final boolean clear;
    private final BiConsumer<Frame, Joint> moves;

    /** clear: you can see through it. moves is asked for every part how it stands now. */
    Model(String name, boolean clear, BiConsumer<Frame, Joint> moves) {
        this.name = name;
        this.clear = clear;
        this.moves = moves;
    }

    private record Shapes(Map<String, Integer> colors, Map<String, List<Part>> models) {
    }

    private record Part(String name, @SerializedName("in") String inside, float[] at, float[] turn, float[][] boxes) {
    }

    /** A part while it moves. */
    static final class Joint {
        String name;
        float x;
        float y;
        float z;
        float turnX;
        float turnY;
        float turnZ;
        float wide;
        float high;
        /** How much light its glowing boxes give. */
        float glow;

        /** The number at the end of the name. */
        int number() {
            return this.name.charAt(this.name.length() - 1) - '0';
        }
    }

    private static Shapes shapes() {
        if (shapes == null) {
            // Next to this class, so it is there before Minecraft's own files are
            try (Reader reader = new InputStreamReader(Model.class.getResourceAsStream("/assets/arete/wear/models.json"),
                StandardCharsets.UTF_8)) {
                shapes = new Gson().fromJson(reader, Shapes.class);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return shapes;
    }

    /** The field of a color in the palette. */
    static int color(String name) {
        return shapes().colors.get(name);
    }

    @Override
    public void draw(Frame frame) {
        List<Part> parts = shapes().models.get(this.name);
        PoseStack stack = new PoseStack();
        PoseStack.Pose[] poses = new PoseStack.Pose[parts.size()];
        float[] glows = new float[parts.size()];
        Joint joint = new Joint();
        joint.name = "";
        joint.wide = joint.high = joint.glow = 1;
        // The whole thing first: where it sits on the player
        this.moves.accept(frame, joint);
        for (int i = 0; i < poses.length; i++) {
            Part part = parts.get(i);
            stack.pushPose();
            if (part.inside != null) {
                for (int k = 0; k < i; k++) {
                    if (parts.get(k).name.equals(part.inside)) {
                        stack.last().set(poses[k]);
                    }
                }
            }
            joint.name = part.name;
            joint.x = part.at[0];
            joint.y = part.at[1];
            joint.z = part.at[2];
            joint.turnX = part.turn[0];
            joint.turnY = part.turn[1];
            joint.turnZ = part.turn[2];
            joint.wide = joint.high = joint.glow = 1;
            this.moves.accept(frame, joint);
            stack.translate(joint.x * Frame.PIXEL, joint.y * Frame.PIXEL, joint.z * Frame.PIXEL);
            stack.rotateAround(new Quaternionf().rotationZYX(joint.turnZ, joint.turnY, joint.turnX), 0, 0, 0);
            stack.scale(joint.wide, joint.high, joint.wide);
            poses[i] = stack.last().copy();
            glows[i] = joint.glow;
            stack.popPose();
        }
        frame.paint(this.clear ? RenderTypes.entityTranslucent(PALETTE) : RenderTypes.entityCutout(PALETTE),
            (base, to) -> this.boxes(base, poses, parts, glows, to, frame.light(), false));
        if (!this.clear) {
            frame.paint(RenderTypes.eyes(PALETTE), (base, to) -> this.boxes(base, poses, parts, glows, to, frame.light(), true));
        }
    }

    private void boxes(PoseStack.Pose base, PoseStack.Pose[] poses, List<Part> parts, float[] glows, VertexConsumer to, int light,
                       boolean onlyGlow) {
        PoseStack stack = new PoseStack();
        for (int i = 0; i < poses.length; i++) {
            stack.last().set(base);
            stack.last().pose().mul(poses[i].pose());
            stack.last().normal().mul(poses[i].normal());
            for (float[] box : parts.get(i).boxes) {
                boolean glows1 = box[7] > 0;
                if (glows1 || !onlyGlow) {
                    box(stack.last(), to, box[0], box[1], box[2], box[3], box[4], box[5], (int) box[6],
                        onlyGlow ? Frame.glow(glows[i] * 0.6f) : -1, glows1 ? Frame.FULL_LIGHT : light);
                }
            }
        }
    }

    /** A box in pixels of the skin. field is the number of its color. */
    static void box(PoseStack.Pose pose, VertexConsumer to, float x0, float y0, float z0, float x1, float y1, float z1, int field,
                    int tint, int light) {
        float rows = (float) Math.ceil(shapes().colors.size() / (double) ACROSS);
        float u = field % ACROSS / (float) ACROSS, v = field / ACROSS / rows, du = 1f / ACROSS / CELL, dv = 1 / rows / CELL;
        float wide = Math.min(CELL, x1 - x0), high = Math.min(CELL, y1 - y0), deep = Math.min(CELL, z1 - z0);
        x0 *= Frame.PIXEL;
        y0 *= Frame.PIXEL;
        z0 *= Frame.PIXEL;
        x1 *= Frame.PIXEL;
        y1 *= Frame.PIXEL;
        z1 *= Frame.PIXEL;
        float uw = u + wide * du, ud = u + deep * du, vh = v + high * dv, vd = v + deep * dv;
        quad(pose, to, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, u, v, uw, vh, tint, light, 0, 0, -1);
        quad(pose, to, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, u, v, uw, vh, tint, light, 0, 0, 1);
        quad(pose, to, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, u, v, ud, vh, tint, light, -1, 0, 0);
        quad(pose, to, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, u, v, ud, vh, tint, light, 1, 0, 0);
        quad(pose, to, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, u, v, uw, vd, tint, light, 0, -1, 0);
        quad(pose, to, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u, v, uw, vd, tint, light, 0, 1, 0);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer to, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float u0, float v0, float u1, float v1,
                             int tint, int light, float nx, float ny, float nz) {
        Frame.corner(pose, to, ax, ay, az, tint, u0, v0, light, nx, ny, nz);
        Frame.corner(pose, to, bx, by, bz, tint, u0, v1, light, nx, ny, nz);
        Frame.corner(pose, to, cx, cy, cz, tint, u1, v1, light, nx, ny, nz);
        Frame.corner(pose, to, dx, dy, dz, tint, u1, v0, light, nx, ny, nz);
    }
}
