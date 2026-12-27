package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.screen.Travel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Goes on where connecting stopped. A portal keeps Minecraft's own swirl. */
@Mixin(LevelLoadingScreen.class)
abstract class LevelLoadingScreenMixin {
    @Shadow private float smoothedProgress;
    @Shadow private LevelLoadingScreen.Reason reason;

    //#if 26.4
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void arete$draw(GuiGraphicsExtractor graphics, CallbackInfo info) {
    //#else
    //$ @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    //$ private void arete$draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
    //#endif
        if (AreteUi.SETTINGS.travel && this.reason == LevelLoadingScreen.Reason.OTHER) {
            info.cancel();
            boolean own = Minecraft.getInstance().hasSingleplayerServer();
            Travel.draw(graphics, Component.translatable("multiplayer.downloadingTerrain"),
                own ? this.smoothedProgress : 0.75f + this.smoothedProgress / 4, 0);
        }
    }

    //#if 26.4
    @Inject(method = "extractRenderState", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/LevelLoadTracker;statusView()Lnet/minecraft/server/level/progress/ChunkLoadStatusView;"))
    private void arete$noMap(GuiGraphicsExtractor graphics, CallbackInfo info) {
    //#else
    //$ @Inject(method = "extractRenderState", cancellable = true, at = @At(value = "INVOKE",
    //$     target = "Lnet/minecraft/client/multiplayer/LevelLoadTracker;statusView()Lnet/minecraft/server/level/progress/ChunkLoadStatusView;"))
    //$ private void arete$noMap(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
    //#endif
        if (AreteUi.SETTINGS.travel && this.reason == LevelLoadingScreen.Reason.OTHER) {
            info.cancel();
        }
    }
}
