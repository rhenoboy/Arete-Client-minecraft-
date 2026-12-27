package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Rounded;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.layouts.LayoutElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lists lie on the same dark picture as the rest of the menu, without lines around them. */
@Mixin(AbstractSelectionList.class)
abstract class SelectionListMixin {
    @Inject(method = {"extractListBackground", "extractListSeparators"}, at = @At("HEAD"), cancellable = true)
    private void arete$open(GuiGraphicsExtractor graphics, CallbackInfo info) {
        info.cancel();
    }

    @Inject(method = "extractSelection", at = @At("HEAD"), cancellable = true)
    private void arete$chosen(GuiGraphicsExtractor graphics, @Coerce LayoutElement entry, int outline, CallbackInfo info) {
        if (AreteUi.SETTINGS.round) {
            info.cancel();
            Rounded.chosen(graphics, entry.getX(), entry.getY(), entry.getWidth(), entry.getHeight(), outline);
        }
    }
}
