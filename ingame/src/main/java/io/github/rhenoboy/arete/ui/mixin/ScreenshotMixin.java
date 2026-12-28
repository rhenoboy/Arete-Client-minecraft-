package io.github.rhenoboy.arete.ui.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import io.github.rhenoboy.arete.ui.photos.Photos;
import java.io.File;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A new photo gets a card on the screen, and the card of the one before stays out of it. */
@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
    private static final String GRAB =
        "grab(Ljava/io/File;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V";

    @Inject(method = GRAB, at = @At("HEAD"), cancellable = true)
    private static void arete$withoutCard(File game, RenderTarget screen, Consumer<Component> told, CallbackInfo info) {
        if (Photos.waits(() -> Screenshot.grab(game, screen, told))) {
            info.cancel();
        }
    }

    @ModifyVariable(method = GRAB, at = @At("HEAD"), argsOnly = true)
    private static Consumer<Component> arete$card(Consumer<Component> told) {
        return Photos.hear(told);
    }
}
