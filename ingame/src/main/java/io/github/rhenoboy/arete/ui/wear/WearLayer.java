package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;

/** Puts everything that a player wears from Arete on them. */
public final class WearLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public WearLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
        super(renderer);
    }

    @Override
    public void submit(PoseStack stack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        Wear.Look look = ((Wear.Carrier) state).arete$look();
        if (look.pieces.isEmpty() || state.isInvisible) {
            return;
        }
        Frame frame = new Frame(stack, collector, light, state, this.getParentModel(), look);
        for (Piece piece : look.pieces.values()) {
            if (free(piece.slot, state)) {
                stack.pushPose();
                piece.drawer.draw(frame);
                stack.popPose();
            }
        }
    }

    /** What the player really wears in the game is more important, others have to see that. */
    private static boolean free(Slot slot, AvatarRenderState state) {
        return switch (slot) {
            case CAPE, WINGS -> !state.chestEquipment.has(DataComponents.GLIDER);
            case HEAD -> state.headEquipment.isEmpty();
            case SHOULDER -> state.parrotOnLeftShoulder == null;
            default -> true;
        };
    }
}
