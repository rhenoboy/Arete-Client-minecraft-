package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.draw.Rounded;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every button, slider and text field is a sprite that goes through here, also those of other mods. */
@Mixin(GuiGraphicsExtractor.class)
abstract class GuiGraphicsMixin {
    @Inject(at = @At("HEAD"), cancellable = true,
        method = "blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIIII)V")
    private void arete$round(GuiPipeline pipeline, Identifier sprite, int x, int y, int width, int height, int color,
        CallbackInfo info) {
        if (Rounded.draw((GuiGraphicsExtractor) (Object) this, sprite, x, y, width, height, color)) {
            info.cancel();
        }
    }
}
