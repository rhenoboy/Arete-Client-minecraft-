package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.MenuLetters;
import io.github.rhenoboy.arete.ui.screen.Backdrop;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Behind every other menu: the picture of the title screen, blurred and darker. */
@Mixin(Screen.class)
abstract class ScreenMixin {
    //#if 26.4
    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void arete$picture(GuiGraphicsExtractor graphics, CallbackInfo info) {
    //#else
    //$ @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    //$ private void arete$picture(GuiGraphicsExtractor graphics, float delta, CallbackInfo info) {
    //#endif
        info.cancel();
        try (Canvas canvas = Canvas.open(graphics)) {
            Backdrop.draw(canvas);
        }
    }

    @Inject(method = "extractMenuBackgroundTexture", at = @At("HEAD"), cancellable = true)
    private static void arete$dark(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, float u, float v, int width,
        int height, CallbackInfo info) {
        info.cancel();
        graphics.fill(x, y, x + width, y + height, Look.fade(Look.PAGE, 0.72f));
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void arete$letters(CallbackInfo info) {
        MenuLetters.enter((Screen) (Object) this);
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
    private void arete$lettersDone(CallbackInfo info) {
        MenuLetters.leave();
    }
}
