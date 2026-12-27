package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.rhenoboy.arete.ui.AreteUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** With F5 you see your own name too. The little you in the inventory stays without it. */
@Mixin(LivingEntityRenderer.class)
abstract class OwnNameMixin {
    @ModifyReturnValue(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("RETURN"))
    private boolean arete$own(boolean shown, LivingEntity entity, double distance) {
        var mc = Minecraft.getInstance();
        if (shown || entity != mc.player || !AreteUi.SETTINGS.ownName) {
            return shown;
        }
        //#if 26.2
        boolean hidden = mc.gui.hud.isHidden();
        //#else
        //$ boolean hidden = mc.options.hideGui;
        //#endif
        return !hidden && !mc.options.getCameraType().isFirstPerson() && !entity.isInvisible() && !entity.isVehicle()
            && !(mc.gui.screen() instanceof AbstractContainerScreen);
    }
}
