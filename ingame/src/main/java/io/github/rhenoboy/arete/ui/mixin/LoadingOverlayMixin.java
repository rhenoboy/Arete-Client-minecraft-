package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.screen.Opening;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Arete loading screen in place of the red one. The loading itself does not change. */
@Mixin(LoadingOverlay.class)
abstract class LoadingOverlayMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private boolean fadeIn;
    @Shadow private float currentProgress;
    @Shadow private long fadeOutStart;
    @Shadow private long fadeInStart;

    //#if 26.4
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void arete$draw(GuiGraphicsExtractor graphics, CallbackInfo info) {
    //#else
    //$ @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    //$ private void arete$draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
    //#endif
        if (!AreteUi.SETTINGS.loading) {
            return;
        }
        info.cancel();
        long now = Util.getMillis();
        //#if 26.4
        //#else
        //$ if (this.fadeIn && this.fadeInStart == -1) {
        //$     this.fadeInStart = now;
        //$ }
        //$ this.currentProgress = Math.clamp(this.currentProgress * 0.95f + this.reload.getActualProgress() * 0.05f, 0, 1);
        //#endif
        float open = 0;
        if (this.fadeOutStart > -1) {
            open = Math.clamp((now - this.fadeOutStart) / (float) Opening.OPEN_MILLIS, 0, 1);
        } else if (this.fadeIn) {
            open = 1 - Math.clamp((now - this.fadeInStart) / 500f, 0, 1);
        }
        var mc = this.minecraft;
        var screen = mc.gui.screen();
        if (open > 0 && screen != null) {
            //#if 26.4
            graphics.extractWithoutMouse(() -> screen.extractRenderStateWithTooltipAndSubtitles(graphics));
            //#else
            //$ screen.extractRenderStateWithTooltipAndSubtitles(graphics, 0, 0, delta);
            //#endif
            graphics.nextStratum();
        } else {
            //#if 26.2
            this.minecraft.gui.hud.extractDeferredSubtitles();
            //#else
            //$ this.minecraft.gui.extractDeferredSubtitles();
            //#endif
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            Opening.draw(canvas, this.fadeOutStart > -1 ? 1 : this.currentProgress, open);
        }
        if (this.fadeOutStart > -1 && open >= 1) {
            mc.gui.setOverlay(null);
        }
    }
}
