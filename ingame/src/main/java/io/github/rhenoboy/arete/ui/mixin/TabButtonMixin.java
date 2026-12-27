package io.github.rhenoboy.arete.ui.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The chosen tab is round, without a dark block over it. */
//#if 26.2
@Mixin(net.minecraft.client.gui.components.tabs.MenuTabBar.MenuTabButton.class)
//#else
//$ @Mixin(net.minecraft.client.gui.components.TabButton.class)
//#endif
abstract class TabButtonMixin {
    //#if 26.4
    @Inject(method = "extractMenuBackground", at = @At("HEAD"), cancellable = true)
    //#else
    //#if 26.2
    //$ @Inject(method = "renderMenuBackground", at = @At("HEAD"), cancellable = true)
    //#else
    //$ @Inject(method = "extractMenuBackground", at = @At("HEAD"), cancellable = true)
    //#endif
    //#endif
    private void arete$open(CallbackInfo info) {
        if (io.github.rhenoboy.arete.ui.AreteUi.SETTINGS.round) {
            info.cancel();
        }
    }
}
