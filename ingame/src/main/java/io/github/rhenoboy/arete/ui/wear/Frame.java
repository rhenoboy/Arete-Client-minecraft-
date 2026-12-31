package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.BiConsumer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * One player in one frame, for the pieces that they wear. The drawing itself happens a bit later, when the model of the
 * player may already stand like somebody else, so everything that moves is worked out before {@link #paint}.
 */
record Frame(PoseStack stack, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel model, Wear.Look look) {
    static final int FULL_LIGHT = 0xF000F0;
    static final float PIXEL = 1 / 16f;

    /** In ticks, 20 a second. */
    float age() {
        return this.state.ageInTicks;
    }

    float walk() {
        return Math.min(1, this.state.walkAnimationSpeed);
    }

    static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("arete", "textures/wear/" + name + ".png");
    }

    void paint(RenderType type, BiConsumer<PoseStack.Pose, VertexConsumer> paint) {
        this.collector.submitCustomGeometry(this.stack, type, paint::accept);
    }

    static void corner(PoseStack.Pose pose, VertexConsumer to, float x, float y, float z, int color, float u, float v, int light,
                       float nx, float ny, float nz) {
        to.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose, nx, ny, nz);
    }

    /** How strong a glow is, 0 to 1. */
    static int glow(float strength) {
        return Math.clamp((int) (strength * 255), 0, 255) << 24 | 0xFFFFFF;
    }
}
