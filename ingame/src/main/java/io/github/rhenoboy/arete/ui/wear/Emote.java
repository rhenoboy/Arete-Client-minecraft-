package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.joml.Quaternionf;

/** A move of the whole body. Angles are in radians, places in pixels of the skin (16 is one block), y goes down. */
public enum Emote {
    WAVE(2.4f, false) {
        @Override
        void pose(Body body, float t) {
            body.head(0.08f, 0, 0.12f * sin(t * 5));
            body.right(-0.15f, 0, 2.55f + 0.32f * sin(t * 11));
            body.left(0.05f, 0, -0.1f);
        }
    },
    CHEER(2.4f, false) {
        @Override
        void pose(Body body, float t) {
            float up = Math.abs(sin(t * 7.5f));
            body.root.y = -5 * up;
            body.head(-0.25f, 0, 0);
            body.right(-0.1f, 0, 2.5f + 0.35f * up);
            body.left(-0.1f, 0, -2.5f - 0.35f * up);
            body.legs(0.25f * up, -0.3f * up, 0.06f);
        }
    },
    CLAP(2.6f, false) {
        @Override
        void pose(Body body, float t) {
            float open = 0.5f + 0.5f * sin(t * 17);
            body.head(0.1f + 0.05f * sin(t * 17), 0, 0);
            body.right(-1.35f, -0.62f + 0.55f * open, 0);
            body.left(-1.35f, 0.62f - 0.55f * open, 0);
        }
    },
    BOW(2.6f, false) {
        @Override
        void pose(Body body, float t) {
            float down = ease(Math.min(t, 2.4f - t) / 0.6f);
            body.bend(0.95f * down);
            body.head(0.75f * down, 0, 0);
            body.right(-0.95f * down, -0.75f * down, 0.1f);
            body.left(0.85f * down, 0, -0.25f);
        }
    },
    GROOVE(0, true) {
        @Override
        void pose(Body body, float t) {
            float beat = t * 6.6f, side = sin(beat / 2), hop = Math.abs(sin(beat / 2));
            body.root.y = 1.2f - 1.7f * hop;
            body.root.x = 1.6f * side;
            body.turn(0, 0.45f * side, 0.09f * side);
            body.head(0.12f - 0.2f * hop, -0.35f * side, -0.16f * side);
            body.right(-1.5f - 0.95f * side, -0.35f, 0.25f);
            body.left(-1.5f + 0.95f * side, 0.35f, -0.25f);
            body.legs(-0.42f * Math.max(0, side), -0.42f * Math.max(0, -side), 0.1f);
        }
    },
    SIT(0, true) {
        @Override
        void pose(Body body, float t) {
            body.root.y = 10;
            body.head(0.03f * sin(t * 1.3f), 0.18f * sin(t * 0.5f), 0);
            body.right(-0.62f, 0.12f, 0.08f);
            body.left(-0.62f, -0.12f, -0.08f);
            body.legs(-1.5f, -1.5f, 0);
            body.spread(0.24f);
        }
    },
    FLOAT(0, true) {
        @Override
        void pose(Body body, float t) {
            body.root.y = -7 + 1.6f * sin(t * 1.5f);
            body.head(0.22f, 0, 0);
            body.right(-0.75f, 0.35f, 0.42f);
            body.left(-0.75f, -0.35f, -0.42f);
            body.legs(-1.42f, -1.42f, 0);
            body.spread(-0.62f);
        }
    },
    FLIP(1.5f, false) {
        @Override
        void pose(Body body, float t) {
            float part = Math.clamp((t - 0.25f) / 0.8f, 0, 1), tuck = sin(part * PI);
            float ready = ease(Math.min(t / 0.2f, (0.4f - t) / 0.2f)) + ease(Math.min((t - 0.95f) / 0.12f, (1.35f - t) / 0.2f));
            body.root.y = -26 * tuck + 2 * ready;
            // Backwards and once around. At the end that is standing again
            body.turn(2 * PI * ease(part), 0, 0);
            body.head(-0.3f + 0.7f * tuck, 0, 0);
            body.right(ready * 0.9f - 1.6f * tuck, 0, 0.2f);
            body.left(ready * 0.9f - 1.6f * tuck, 0, -0.2f);
            body.legs(-1.5f * tuck - 0.3f * ready, -1.5f * tuck - 0.3f * ready, 0.03f);
        }
    };

    static final float BLEND = 0.22f;
    private static final float PI = (float) Math.PI;

    private final float seconds;
    private final boolean loops;

    Emote(float seconds, boolean loops) {
        this.seconds = seconds;
        this.loops = loops;
    }

    /** Fills in how the body stands after t seconds. */
    abstract void pose(Body body, float t);

    public String id() {
        return this.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Null when this version does not have it. */
    static Emote of(String id) {
        for (Emote emote : values()) {
            if (emote.id().equals(id)) {
                return emote;
            }
        }
        return null;
    }

    public float seconds() {
        return this.seconds;
    }

    /** Goes on until the player walks away. */
    public boolean loops() {
        return this.loops;
    }

    private static float sin(float x) {
        return (float) Math.sin(x);
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** Puts the arms, legs and head right, after Minecraft did. The same for the skin and for armor. */
    public static void apply(HumanoidModel<?> model, Wear.Look look) {
        if (look.emote != null) {
            Body body = new Body(look.weight);
            look.emote.pose(body, look.time);
            body.apply(model);
        }
    }

    /** Moves and turns the player as a whole. */
    public static void move(AvatarRenderState state, PoseStack stack) {
        Wear.Look look = ((Wear.Carrier) state).arete$look();
        if (look.emote == null) {
            return;
        }
        Body body = new Body(look.weight);
        look.emote.pose(body, look.time);
        float weight = look.weight;
        // Here y still goes up, and one block is 16 pixels
        stack.translate(-body.root.x * weight / 16, -body.root.y * weight / 16, body.root.z * weight / 16);
        // A flip is a whole turn, so it can't be faded: half of it would be upside down
        float spin = look.emote == FLIP ? 1 : weight;
        stack.rotateAround(new Quaternionf().rotationXYZ(body.turnX * spin, body.turnY * spin, body.turnZ * spin), 0, 0.95f, 0);
    }

    /** How a body stands, and how much of that counts (the rest is how Minecraft had it). */
    static final class Body {
        final org.joml.Vector3f root = new org.joml.Vector3f();
        private final float weight;
        private final float[] head = new float[3];
        private final float[] right = new float[3];
        private final float[] left = new float[3];
        private float turnX;
        private float turnY;
        private float turnZ;
        private float bend;
        private float rightLeg;
        private float leftLeg;
        private float apart;
        private float spread;

        private Body(float weight) {
            this.weight = weight;
        }

        void head(float x, float y, float z) {
            set(this.head, x, y, z);
        }

        void right(float x, float y, float z) {
            set(this.right, x, y, z);
        }

        void left(float x, float y, float z) {
            set(this.left, x, y, z);
        }

        void turn(float x, float y, float z) {
            this.turnX = x;
            this.turnY = y;
            this.turnZ = z;
        }

        /** Leans forward from the hips. */
        void bend(float angle) {
            this.bend = angle;
        }

        void legs(float right, float left, float apart) {
            this.rightLeg = right;
            this.leftLeg = left;
            this.apart = apart;
        }

        /** Turns the feet out, or in with less than 0. */
        void spread(float angle) {
            this.spread = angle;
        }

        private static void set(float[] angles, float x, float y, float z) {
            angles[0] = x;
            angles[1] = y;
            angles[2] = z;
        }

        private float mix(float from, float to) {
            return from + (to - from) * this.weight;
        }

        private void turn(ModelPart part, float x, float y, float z) {
            part.xRot = this.mix(part.xRot, x);
            part.yRot = this.mix(part.yRot, y);
            part.zRot = this.mix(part.zRot, z);
        }

        private void apply(HumanoidModel<?> model) {
            this.turn(model.head, this.head[0], this.head[1], this.head[2]);
            this.turn(model.body, this.bend, 0, 0);
            this.turn(model.rightArm, this.right[0], this.right[1], this.right[2]);
            this.turn(model.leftArm, this.left[0], this.left[1], this.left[2]);
            this.turn(model.rightLeg, this.rightLeg, this.spread, this.apart);
            this.turn(model.leftLeg, this.leftLeg, -this.spread, -this.apart);
            if (this.bend != 0) {
                // The body hangs from the neck. Keep the hips where they are, 12 pixels lower, and move what is above
                float down = 12 - 12 * (float) Math.cos(this.bend), front = -12 * (float) Math.sin(this.bend);
                for (ModelPart part : new ModelPart[] {model.head, model.body, model.rightArm, model.leftArm}) {
                    part.y += down * this.weight;
                    part.z += front * this.weight;
                }
            }
        }
    }
}
