package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.wear.Emote;
import io.github.rhenoboy.arete.ui.wear.Wear;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The body and the armor on it move together. */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void arete$emote(HumanoidRenderState state, CallbackInfo info) {
        if (state instanceof Wear.Carrier carrier) {
            Emote.apply((HumanoidModel<?>) (Object) this, carrier.arete$look());
        }
    }
}
