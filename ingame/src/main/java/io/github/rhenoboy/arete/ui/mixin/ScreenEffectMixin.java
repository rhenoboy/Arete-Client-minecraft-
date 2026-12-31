package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.rhenoboy.arete.ui.pvp.Sight;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lower flames and a smaller totem in front of your eyes. */
@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectMixin {
    //#if 26.2
    private static final String FIRE = "submitFire";
    //#else
    //$ private static final String FIRE = "renderFire";
    //#endif

    @Inject(method = FIRE, at = @At("HEAD"))
    private static void arete$lower(CallbackInfo info, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) PoseStack pose) {
        pose.pushPose();
        Sight.fire(pose);
    }

    @Inject(method = FIRE, at = @At("RETURN"))
    private static void arete$back(CallbackInfo info, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) PoseStack pose) {
        pose.popPose();
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void arete$noTotem(CallbackInfo info) {
        if (Sight.totem() <= 0.01f) {
            info.cancel();
        }
    }

    @WrapOperation(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
    private void arete$totem(PoseStack pose, float x, float y, float z, Operation<Void> scale) {
        float size = Sight.totem();
        scale.call(pose, x * size, y * size, z * size);
    }
}
