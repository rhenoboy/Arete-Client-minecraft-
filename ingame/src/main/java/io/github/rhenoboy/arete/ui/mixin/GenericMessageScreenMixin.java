package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.screen.Travel;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.FocusableTextWidget;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GenericMessageScreen.class)
abstract class GenericMessageScreenMixin extends Screen {
    @Shadow private FocusableTextWidget textWidget;

    protected GenericMessageScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void arete$textIsInTheCorner(CallbackInfo info) {
        if (!AreteUi.SETTINGS.travel) {
            return;
        }
        //#if 26.4
        this.textWidget.setVisible(false);
        //#else
        //$ this.textWidget.visible = false;
        //#endif
    }

    //#if 26.4
    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void arete$draw(GuiGraphicsExtractor graphics, CallbackInfo info) {
    //#else
    //$ @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    //$ private void arete$draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
    //#endif
        if (AreteUi.SETTINGS.travel) {
            info.cancel();
            Travel.message(graphics, this.title);
        }
    }
}
