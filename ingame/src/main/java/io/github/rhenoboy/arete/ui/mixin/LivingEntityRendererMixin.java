package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.rhenoboy.arete.ui.wear.WearLayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Draws players in their special skin. Who is invisible stays invisible. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
    @ModifyReturnValue(method = "getRenderType", at = @At("RETURN"))
    private RenderType arete$body(RenderType normal, @Local(argsOnly = true) LivingEntityRenderState state,
                                  @Local(argsOnly = true, ordinal = 0) boolean visible) {
        RenderType special = visible && state instanceof AvatarRenderState player ? WearLayer.body(player) : null;
        return special == null ? normal : special;
    }
}
