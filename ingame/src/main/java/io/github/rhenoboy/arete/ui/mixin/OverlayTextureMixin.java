package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.rhenoboy.arete.ui.pvp.Sight;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Another color for someone who takes damage. */
@Mixin(OverlayTexture.class)
abstract class OverlayTextureMixin {
    @ModifyExpressionValue(method = "<init>", at = @At(value = "CONSTANT", args = "intValue=-1291911168"))
    private int arete$red(int red) {
        return Sight.red(red);
    }

    @Inject(method = "getTextureView", at = @At("HEAD"), cancellable = true)
    private void arete$own(CallbackInfoReturnable<GpuTextureView> info) {
        OverlayTexture own = Sight.overlay();
        if (own != null && own != (Object) this) {
            info.setReturnValue(own.getTextureView());
        }
    }
}
