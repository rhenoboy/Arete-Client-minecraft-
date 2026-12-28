package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.hud.HudPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//#if 26.2
@Mixin(net.minecraft.client.gui.Hud.class)
//#else
//$ @Mixin(net.minecraft.client.gui.Gui.class)
//#endif
abstract class HudMixin {
    //#if 26.4
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void arete$parts(GuiGraphicsExtractor graphics, CallbackInfo info) {
    //#else
    //$ @Inject(method = "extractRenderState", at = @At("TAIL"))
    //$ private void arete$parts(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker delta, CallbackInfo info) {
    //#endif
        var mc = Minecraft.getInstance();
        //#if 26.2
        boolean hidden = mc.gui.hud.isHidden();
        //#else
        //$ boolean hidden = mc.options.hideGui;
        //#endif
        var screen = mc.gui.screen();
        // F3 uses the same corners. The move screen draws the parts itself, and the Mods screen covers them.
        if (!hidden && !mc.getDebugOverlay().showDebugScreen() && !(screen instanceof LevelLoadingScreen)
            && !(screen instanceof io.github.rhenoboy.arete.ui.screen.MoveScreen)
            && !(screen instanceof io.github.rhenoboy.arete.ui.screen.ModsScreen)
            && !(screen instanceof io.github.rhenoboy.arete.ui.photos.PhotosScreen)) {
            graphics.nextStratum();
            HudPart.drawAll(graphics);
        }
    }
}
