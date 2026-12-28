package io.github.rhenoboy.arete.ui.wear;

import io.github.rhenoboy.arete.ui.wear.Model.Joint;
import org.joml.Quaternionf;

/** How the things made of boxes move. A joint without a name is the whole thing: there it gets its place on the player. */
final class Moves {
    private Moves() {
    }

    private static float sin(double x) {
        return (float) Math.sin(x);
    }

    static void laurel(Frame frame, Joint joint) {
        if (joint.name.isEmpty()) {
            frame.model().head.translateAndRotate(frame.stack());
        } else if (joint.name.equals("gem")) {
            joint.glow = 0.5f + 0.5f * sin(frame.age() * 0.12);
        } else {
            // A light wind goes through the leaves
            float wind = sin(frame.age() * 0.11 - joint.number() * 0.8);
            joint.turnX += 0.09f * wind;
            joint.y -= 0.12f * wind;
        }
    }

    static void crown(Frame frame, Joint joint) {
        float age = frame.age();
        switch (joint.name) {
            case "" -> frame.model().head.translateAndRotate(frame.stack());
            case "crown" -> {
                joint.y -= 0.35f + 0.3f * sin(age * 0.09);
                joint.turnZ += 0.025f * sin(age * 0.06);
            }
            case "top" -> {
                joint.turnY = age * 0.08f;
                joint.y -= 0.4f + 0.3f * sin(age * 0.13);
            }
            case "gem0", "gem1", "gem2" -> joint.glow = 0.45f + 0.55f * sin(age * 0.16 - joint.number() * 1.4);
            case "left4", "right4" -> joint.glow = 0.7f + 0.3f * sin(age * 0.2);
            default -> {
            }
        }
    }

    static void dragon(Frame frame, Joint joint) {
        float age = frame.age();
        float breath = sin(age * 0.1);
        // Now and then it spreads its wings
        float flap = Math.max(0, sin(age * 0.031) - 0.72f) / 0.28f;
        flap = Math.max(flap, frame.look().air);
        switch (joint.name) {
            case "" -> {
                frame.model().body.translateAndRotate(frame.stack());
                frame.stack().translate(6.1f * Frame.PIXEL, 0, 0.3f * Frame.PIXEL);
            }
            case "body" -> joint.high = 1 + 0.025f * breath;
            case "neck" -> joint.turnX += 0.06f * breath;
            case "head" -> {
                joint.turnY = 0.65f * look(age * 0.021f) + frame.state().yRot * 0.006f;
                joint.turnX += 0.12f * sin(age * 0.047);
                joint.turnZ = 0.14f * look(age * 0.017f + 2);
            }
            case "jaw" -> joint.turnX = 0.1f + 0.45f * Math.max(0, sin(age * 0.027 + 1) - 0.85f) / 0.15f;
            case "leftwing", "rightwing", "lefttip", "righttip" -> {
                float side = joint.name.startsWith("left") ? 1 : -1;
                boolean tip = joint.name.endsWith("tip");
                float beat = sin(age * 0.75 - (tip ? 0.9 : 0));
                float closed = tip ? -2.3f : -1.05f + 0.05f * breath;
                float open = tip ? 0.25f + 0.35f * beat : -0.45f + 0.55f * beat;
                float angle = closed + (open - closed) * flap;
                if (tip) {
                    joint.turnY = side * -angle * (1 - flap);
                    joint.turnZ = side * angle * flap;
                } else {
                    joint.turnY = side * angle * (1 - flap);
                    joint.turnZ = side * (-0.15f * (1 - flap) + angle * flap);
                }
            }
            default -> {
                // The tail hangs down and swings
                int i = joint.number();
                joint.turnX += i == 0 ? -0.35f : i < 3 ? -0.12f : 0.34f;
                joint.turnY += (0.1f + 0.05f * i) * sin(age * 0.085 - i * 0.7);
                joint.glow = 0.7f + 0.3f * breath;
            }
        }
    }

    /** Stays a while at a place and then goes to the next, from -1 to 1. */
    private static float look(float t) {
        float s = sin(t * 2 * Math.PI) + 0.5f * sin(t * 5.1);
        return Math.clamp(s * 1.6f, -1, 1);
    }

    static void jelly(Frame frame, Joint joint) {
        float age = frame.age(), swim = age * 0.11f;
        // Quickly together, slowly open again
        float pulse = sin(swim + 0.45 * sin(swim));
        if (joint.name.isEmpty()) {
            frame.stack().translate(1.2f * Frame.PIXEL * sin(age * 0.031), (-19 - 1.8f * sin(swim - 0.9)) * Frame.PIXEL,
                1.2f * Frame.PIXEL * sin(age * 0.023));
            frame.stack().scale(0.85f, 0.85f, 0.85f);
        } else if (joint.name.equals("bell")) {
            joint.wide = 1 + 0.09f * pulse;
            joint.high = 1 - 0.1f * pulse;
            joint.turnZ = 0.07f * sin(age * 0.037);
            joint.turnY = age * 0.012f;
        } else if (joint.name.equals("rim")) {
            joint.wide = 1 + 0.08f * sin(swim - 0.6);
        } else {
            int line = joint.name.charAt(3) - '0', i = joint.number();
            joint.turnX = (0.1f + 0.08f * i) * sin(swim * 0.9 - i * 0.75 + line * 1.9);
            joint.turnZ = (0.1f + 0.08f * i) * sin(swim * 0.8 - i * 0.75 + line * 2.7);
        }
    }

    static void shards(Frame frame, Joint joint) {
        float age = frame.age();
        if (joint.name.isEmpty()) {
            frame.model().head.translateAndRotate(frame.stack());
            frame.stack().rotateAround(new Quaternionf().rotationY(age * 0.02f), 0, 0, 0);
        } else {
            int i = joint.number();
            joint.y -= 0.5f * sin(age * 0.09 + i * 1.257 * 2);
            joint.turnX = 0.12f * sin(age * 0.05 + i * 2.1);
        }
    }

    /** They swim in a round, one on each side, and their bodies bend along. */
    static void koi(Frame frame, Joint joint) {
        float age = frame.age();
        if (joint.name.isEmpty()) {
            frame.stack().translate(0, -18.5f * Frame.PIXEL, 0);
            return;
        }
        boolean second = joint.name.charAt(0) == 'b';
        float angle = age * 0.055f + (second ? (float) Math.PI : 0), radius = 7.5f, swim = age * 0.38f + (second ? 1.7f : 0);
        switch (joint.name.charAt(1)) {
            case '0' -> {
                joint.x = radius * (float) Math.cos(angle);
                joint.z = radius * sin(angle);
                joint.y = 2.2f * sin(angle * 2 + 0.6);
                joint.turnY = (float) Math.PI - angle + 0.1f * sin(swim);
                joint.turnX = 0.35f * (float) Math.cos(angle * 2 + 0.6);
                joint.turnZ = -0.25f;
            }
            case 'l' -> joint.turnZ = 0.35f + 0.4f * sin(swim * 0.6);
            case 'r' -> joint.turnZ = -0.35f - 0.4f * sin(swim * 0.6);
            default -> {
                int i = joint.number();
                // Along the round, and a wave that gets bigger towards the tail
                joint.turnY = 0.22f + (0.06f + 0.055f * i) * sin(swim - i * 0.75);
            }
        }
    }
}
