package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;

/**
 * A skin of soft glass that only players with Arete see, see {@code wear/glass.py}. The body itself is drawn with it, see
 * {@link #of}; what this draws is the light that glides over it.
 */
final class OtherSkin implements Piece.Drawer {
    private static final Identifier WIDE = Glass.texture("skin_wide");
    private static final Identifier SLIM = Glass.texture("skin_slim");
    /** Just outside the second layer of the skin, in pixels. */
    private static final float OUT = 0.33f;

    private static Identifier texture(boolean slim) {
        return slim ? SLIM : WIDE;
    }

    /** How to draw the body of this player, or null when they wear their normal skin. */
    static RenderType of(AvatarRenderState state) {
        return ((Wear.Carrier) state).arete$look().pieces.containsKey(Slot.SKIN)
            ? RenderTypes.entityTranslucent(texture(state.skin.model() == PlayerModelType.SLIM)) : null;
    }

    /** The skin of your own hand, or the same one when you wear nothing special. */
    static Identifier hand(Identifier normal) {
        var player = Minecraft.getInstance().player;
        return player == null || Mine.wear().in(Slot.SKIN) == null ? normal : texture(player.getSkin().model() == PlayerModelType.SLIM);
    }

    /** A wide soft streak of light that goes over everything, 0 to 1. way: how far along it is, in pixels. */
    static float streak(float age, float way) {
        float far = ((way + 14) / 74 - age / 130) % 1;
        far = Math.abs((far + 1) % 1 - 0.5f) / 0.13f;
        return far >= 1 ? 0 : (1 - far * far) * (1 - far * far);
    }

    @Override
    public void draw(Frame frame) {
        var model = frame.model();
        int arm = frame.state().skin.model() == PlayerModelType.SLIM ? 3 : 4;
        new Part(model.head, -4, -8, -4, 8, 8, 8, 0.25f, 0, 0, 0.62f).draw(frame);
        new Part(model.body, -4, 0, -2, 8, 12, 4, 0, 0, 0, 0.6f).draw(frame);
        new Part(model.rightArm, 1 - arm, -2, -2, arm, 12, 4, 0, -5, 2, 0.56f).draw(frame);
        new Part(model.leftArm, -1, -2, -2, arm, 12, 4, 0, 5, 2, 0.56f).draw(frame);
        new Part(model.rightLeg, -2, 0, -2, 4, 12, 4, 0, -2, 12, 0.2f).draw(frame);
        new Part(model.leftLeg, -2, 0, -2, 4, 12, 4, 0, 2, 12, 0.2f).draw(frame);
    }

    /**
     * A box of the player. more: how much further out than OUT. byX, byY: where the part is on the player, so that the
     * light goes on in the next one. milk: how white the glass is.
     */
    private record Part(ModelPart part, float x, float y, float z, int w, int h, int d, float more, float byX, float byY, float milk) {
        void draw(Frame frame) {
            float age = frame.age();
            boolean chest = this.part == frame.model().body;
            frame.stack().pushPose();
            this.part.translateAndRotate(frame.stack());
            // Milk in the glass, the same on all sides
            frame.paint(Glass.type(Glass.PLAIN), (pose, to) -> this.sides(pose, to, OUT + this.more, frame.light(), (px, py, pz, front) -> {
                // Around the pink light it is a bit pink too
                float warm = chest ? (float) Math.exp(-(px * px + (py - 5.6f) * (py - 5.6f)) / 34) : 0;
                return Glass.color(0xFF0000 | Math.round(252 - 62 * warm) << 8 | Math.round(254 - 40 * warm),
                    this.milk * (chest && front ? 1 - 0.6f * pink(px, py) : 1));
            }));
            // The pink light breathes
            float breath = 0.5f + 0.5f * (float) Math.sin(age * 0.07);
            frame.paint(RenderTypes.eyes(Glass.PLAIN), (pose, to) -> this.sides(pose, to, OUT + 0.05f + this.more, Frame.FULL_LIGHT, (px, py, pz, front) -> {
                float light = 0.4f * streak(age, px + this.byX + 1.1f * (py + this.byY) + 0.5f * pz);
                float warm = chest && front ? 0.2f * breath * pink(px, py) : 0, all = Math.max(light + warm, 0.001f);
                return Glass.color(0xFF0000 | Math.round(255 - 95 * warm / all) << 8 | Math.round(255 - 60 * warm / all), all);
            }));
            frame.stack().popPose();
        }

        private static float pink(float px, float py) {
            return (float) Math.exp(-(px * px / 8 + (py - 5.6f) * (py - 5.6f) / 17));
        }

        private interface Paint {
            /** front: on the front or the back. */
            int at(float x, float y, float z, boolean front);
        }

        private void sides(PoseStack.Pose pose, VertexConsumer to, float out, int glow, Paint paint) {
            for (int side = 0; side < 6; side++) {
                int wide = side == 2 || side == 3 ? this.d : this.w, high = side < 4 ? this.h : this.d;
                boolean turned = side == 0 || side == 3 || side == 5;
                for (int a = 0; a < wide; a++) {
                    for (int b = 0; b < high; b += 2) {
                        for (int k = 0; k < 4; k++) {
                            int c = turned ? k : 3 - k;
                            float s = a + (c < 2 ? 0 : 1), t = Math.min(high, b + (c == 1 || c == 2 ? 2 : 0));
                            float su = s + (s / wide * 2 - 1) * out, tv = t + (t / high * 2 - 1) * out;
                            float px = side == 2 ? this.x - out : side == 3 ? this.x + this.w + out : this.x + su;
                            float py = side == 4 ? this.y - out : side == 5 ? this.y + this.h + out : this.y + tv;
                            float pz = side == 0 ? this.z - out : side == 1 ? this.z + this.d + out : this.z + (side < 4 ? su : tv);
                            Frame.corner(pose, to, px * Frame.PIXEL, py * Frame.PIXEL, pz * Frame.PIXEL, paint.at(px, py, pz, side < 2),
                                0.5f, 0.5f, glow, 0, -1, 0);
                        }
                    }
                }
            }
        }
    }
}
