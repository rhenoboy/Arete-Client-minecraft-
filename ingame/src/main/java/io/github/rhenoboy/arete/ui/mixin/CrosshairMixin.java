package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.pvp.Crosshair;
import io.github.rhenoboy.arete.ui.pvp.Pvp;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

//#if 26.2
@Mixin(net.minecraft.client.gui.Hud.class)
//#else
//$ @Mixin(net.minecraft.client.gui.Gui.class)
//#endif
abstract class CrosshairMixin {
    @WrapWithCondition(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private boolean arete$own(GuiGraphicsExtractor graphics, GuiPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {
        if (!Pvp.get().cross.on) {
            return true;
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            Crosshair.draw(canvas, canvas.width / 2, canvas.height / 2, 1);
        }
        return false;
    }
}
