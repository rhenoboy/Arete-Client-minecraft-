package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.draw.MenuLetters;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiTextRenderState.class)
abstract class GuiTextMixin {
    @Shadow @Final @Mutable private FormattedCharSequence text;
    @Shadow @Final @Mutable private boolean dropShadow;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void arete$letters(Font font, FormattedCharSequence text, Matrix3x2fc pose, int x, int y, int color, int background,
        boolean shadow, boolean empty, ScreenRectangle scissor, CallbackInfo info) {
        if (MenuLetters.active()) {
            this.text = MenuLetters.remember(text);
            // The hard shadow is made for big pixels
            this.dropShadow = false;
        }
    }
}
