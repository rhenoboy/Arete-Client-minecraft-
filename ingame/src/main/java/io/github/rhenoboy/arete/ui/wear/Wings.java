package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.rhenoboy.arete.ui.AreteUi;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * The wings. Each picture has three sheets next to each other, see {@code wear/wings.py}. They become thin things of
 * pixels, like an item in your hand, that bend while they beat.
 */
final class Wings implements Piece.Drawer {
    private static final int SIZE = 64;
    private static final int SHEETS = 3;
    /** Where the wing grows from the back, in pixels of its picture. */
    private static final float ROOT = 30;
    /** One pixel of the picture is half a pixel of the skin. */
    private static final float PIXEL = 0.44f / 16;
    private static final float THICK = 0.35f / 16;
    private static final float APART = 0.45f / 16;

    private final String name;
    private final Identifier texture;
    private final Identifier glow;
    private final float open;
    private final float curl;
    private final boolean calm;
    /** Smooth sheets that are not cut in pixels, see {@code wear/glass.py} and {@code wear/dragon.py}. */
    private final boolean smooth;
    private List<Face> faces;

    /** Smooth wings. */
    Wings(String name, float open, float curl) {
        this.name = name;
        this.texture = Glass.texture(name);
        this.glow = Glass.texture(name + "_glow");
        this.open = open;
        this.curl = curl;
        this.calm = true;
        this.smooth = true;
        this.faces = new ArrayList<>();
        for (int i = 0; i < SHEETS * SIZE; i++) {
            for (Side side : new Side[] {Side.FRONT, Side.BACK}) {
                this.faces.add(new Face(i / SIZE, side, i % SIZE, 0, i % SIZE + 1, SIZE));
            }
        }
    }

    /** open: how far the wings point back when you stand still. curl: how much the ends bend. calm: beats slowly. */
    Wings(String name, float open, float curl, boolean calm) {
        this.name = name;
        this.texture = Frame.texture("wings/" + name);
        this.glow = Frame.texture("wings/" + name + "_glow");
        this.open = open;
        this.curl = curl;
        this.calm = calm;
        this.smooth = false;
    }

    @Override
    public void draw(Frame frame) {
        Bent bent = this.bend(frame.age(), frame.walk(), frame.look().air);
        frame.model().body.translateAndRotate(frame.stack());
        boolean cape = frame.look().pieces.containsKey(Slot.CAPE);
        frame.stack().translate(0, 3.5f / 16, (2.3f + (cape ? 0.9f : 0) + (frame.state().chestEquipment.isEmpty() ? 0 : 0.9f)) / 16);
        frame.paint(this.smooth ? Glass.type(this.texture) : RenderTypes.entityCutout(this.texture),
            (pose, to) -> this.both(pose, to, bent, frame.light(), null));
        // Light runs from the body to the ends
        float[] glows = new float[SIZE + 1];
        for (int i = 0; i <= SIZE; i++) {
            glows[i] = 0.5f + 0.5f * (float) Math.pow(0.5 + 0.5 * Math.sin(frame.age() * 0.11 - i * 0.075), 2);
        }
        frame.paint(RenderTypes.eyes(this.glow), (pose, to) -> this.both(pose, to, bent, Frame.FULL_LIGHT, glows));
    }

    /** A flat piece of a sheet: front, back, or one of its edges. In pixels, and x0 to x1 is always along the wing. */
    private record Face(int sheet, Side side, int x0, int y0, int x1, int y1) {
    }

    private enum Side {
        FRONT, BACK, IN, OUT, UP, DOWN
    }

    private List<Face> faces() {
        if (this.faces == null) {
            this.faces = List.of();
            var resource = Minecraft.getInstance().getResourceManager().getResource(this.texture);
            if (resource.isPresent()) {
                try (var stream = resource.get().open(); NativeImage image = NativeImage.read(stream)) {
                    this.faces = cut(image);
                } catch (IOException e) {
                    AreteUi.LOG.warn("Could not read the wings {}", this.name, e);
                }
            }
        }
        return this.faces;
    }

    private static boolean filled(NativeImage image, int sheet, int x, int y) {
        return x >= 0 && x < SIZE && y >= 0 && y < SIZE && image.getPixel(sheet * SIZE + x, y) >>> 24 > 127;
    }

    private static List<Face> cut(NativeImage image) {
        List<Face> faces = new ArrayList<>();
        for (int sheet = 0; sheet < SHEETS; sheet++) {
            for (int x = 0; x < SIZE; x++) {
                for (int y = 0; y < SIZE; y++) {
                    if (!filled(image, sheet, x, y)) {
                        continue;
                    }
                    int start = y;
                    while (filled(image, sheet, x, y + 1)) {
                        y++;
                    }
                    faces.add(new Face(sheet, Side.FRONT, x, start, x + 1, y + 1));
                    faces.add(new Face(sheet, Side.BACK, x, start, x + 1, y + 1));
                    faces.add(new Face(sheet, Side.UP, x, start, x + 1, start + 1));
                    faces.add(new Face(sheet, Side.DOWN, x, y, x + 1, y + 1));
                    for (Side side : new Side[] {Side.IN, Side.OUT}) {
                        int next = side == Side.IN ? x - 1 : x + 1;
                        for (int from = start; from <= y; from++) {
                            if (filled(image, sheet, next, from)) {
                                continue;
                            }
                            int to = from;
                            while (to < y && !filled(image, sheet, next, to + 1)) {
                                to++;
                            }
                            faces.add(new Face(sheet, side, x, from, x + 1, to + 1));
                            from = to;
                        }
                    }
                }
            }
        }
        return List.copyOf(faces);
    }

    /** Where every column of pixels is now, seen from above: the way out and the way back. */
    private static final class Bent {
        private final float[] out = new float[SIZE + 1];
        private final float[] back = new float[SIZE + 1];
        private final float[] cos = new float[SIZE + 1];
        private final float[] sin = new float[SIZE + 1];
    }

    /** age is in ticks, walk is how fast the player goes (0 to 1) and air how much they fly (0 to 1). */
    private Bent bend(float age, float walk, float air) {
        // Two beats that are mixed, because a beat that changes its speed would jump
        float slow = this.calm ? 0.075f : 0.13f, fast = 0.42f;
        Bent bent = new Bent();
        for (int i = 0; i <= SIZE; i++) {
            float part = (float) i / SIZE;
            float rest = (this.calm ? 0.09f : 0.28f) * (float) Math.sin(age * slow - part * 0.9f);
            float beat = 0.62f * (float) Math.sin(age * fast - part * 1.3f);
            float base = this.open + 0.22f * walk + rest * (1 - air) + (beat - 0.25f) * air;
            float angle = base + this.curl * part * part * (1 - air * 0.6f);
            bent.cos[i] = (float) Math.cos(angle);
            bent.sin[i] = (float) Math.sin(angle);
            if (i > 0) {
                bent.out[i] = bent.out[i - 1] + PIXEL * (bent.cos[i] + bent.cos[i - 1]) / 2;
                bent.back[i] = bent.back[i - 1] + PIXEL * (bent.sin[i] + bent.sin[i - 1]) / 2;
            }
        }
        return bent;
    }

    /** Draws both wings, or with glows only the light on them. The middle of the back is at 0, 0, 0. */
    private void both(PoseStack.Pose pose, VertexConsumer to, Bent bent, int light, float[] glows) {
        for (Face face : this.faces()) {
            if (glows != null && face.side != Side.FRONT && face.side != Side.BACK) {
                continue;
            }
            int color = glows == null ? -1 : Frame.glow(glows[face.x0]);
            piece(pose, to, bent, light, color, face, -1);
            piece(pose, to, bent, light, color, face, 1);
        }
    }

    private static void piece(PoseStack.Pose pose, VertexConsumer to, Bent bent, int light, int color, Face face, int mirror) {
        // The last sheet is the one that others see from behind
        float middle = (face.sheet - 1) * APART, near = middle - THICK / 2, far = middle + THICK / 2;
        float up = (face.y0 - ROOT) * PIXEL, down = (face.y1 - ROOT) * PIXEL;
        float u0 = (float) (face.sheet * SIZE + face.x0) / (SIZE * SHEETS), u1 = (float) (face.sheet * SIZE + face.x1) / (SIZE * SHEETS);
        float v0 = (float) face.y0 / SIZE, v1 = (float) face.y1 / SIZE;
        int a = face.x0, b = face.x1;
        float cos = bent.cos[a] * mirror, sin = bent.sin[a];
        switch (face.side) {
            case FRONT, BACK -> {
                float z = face.side == Side.BACK ? far : near, way = face.side == Side.BACK ? 1 : -1;
                float nx = -bent.sin[a] * mirror * way, nz = bent.cos[a] * way;
                // A sheet of glass gets its light from above, on both sides
                float ny = face.y1 - face.y0 == SIZE ? -1 : 0;
                nx *= 1 + ny;
                nz *= 1 + ny;
                boolean turned = way * mirror > 0;
                int c0 = turned ? b : a, c1 = turned ? a : b;
                float w0 = turned ? u1 : u0, w1 = turned ? u0 : u1;
                corner(pose, to, bent, c0, up, z, w0, v0, mirror, light, color, nx, ny, nz);
                corner(pose, to, bent, c0, down, z, w0, v1, mirror, light, color, nx, ny, nz);
                corner(pose, to, bent, c1, down, z, w1, v1, mirror, light, color, nx, ny, nz);
                corner(pose, to, bent, c1, up, z, w1, v0, mirror, light, color, nx, ny, nz);
            }
            case UP, DOWN -> {
                float y = face.side == Side.UP ? up : down, way = face.side == Side.UP ? -1 : 1;
                corner(pose, to, bent, a, y, near, u0, v0, mirror, light, color, 0, way, 0);
                corner(pose, to, bent, a, y, far, u0, v1, mirror, light, color, 0, way, 0);
                corner(pose, to, bent, b, y, far, u1, v1, mirror, light, color, 0, way, 0);
                corner(pose, to, bent, b, y, near, u1, v0, mirror, light, color, 0, way, 0);
            }
            default -> {
                int x = face.side == Side.IN ? a : b, way = face.side == Side.IN ? -1 : 1;
                corner(pose, to, bent, x, up, near, u0, v0, mirror, light, color, cos * way, 0, sin * way);
                corner(pose, to, bent, x, down, near, u0, v1, mirror, light, color, cos * way, 0, sin * way);
                corner(pose, to, bent, x, down, far, u1, v1, mirror, light, color, cos * way, 0, sin * way);
                corner(pose, to, bent, x, up, far, u1, v0, mirror, light, color, cos * way, 0, sin * way);
            }
        }
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer to, Bent bent, int column, float y, float z, float u, float v,
                               int mirror, int light, int color, float nx, float ny, float nz) {
        float x = (0.6f / 16 + bent.out[column] - bent.sin[column] * z) * mirror;
        Frame.corner(pose, to, x, y, bent.back[column] + bent.cos[column] * z, color, u, v, light, nx, ny, nz);
    }
}
