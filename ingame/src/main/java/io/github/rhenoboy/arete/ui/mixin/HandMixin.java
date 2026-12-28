package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.rhenoboy.arete.ui.pvp.Sizes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//#if 26.3
@Mixin(net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer.class)
//#else
//$ @Mixin(net.minecraft.client.renderer.ItemInHandRenderer.class)
//#endif
abstract class HandMixin {
    //#if 26.2
    private static final String METHOD = "submitArmWithItem";
    //#else
    //$ private static final String METHOD = "renderArmWithItem";
    //#endif

    @Inject(method = METHOD, at = @At(value = "INVOKE", ordinal = 0, shift = At.Shift.AFTER,
        target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V"))
    private void arete$size(CallbackInfo info, @Local(argsOnly = true) PoseStack pose, @Local(argsOnly = true) InteractionHand hand,
                            @Local(argsOnly = true) ItemStack stack) {
        Sizes.apply(pose, hand, stack);
    }
}
