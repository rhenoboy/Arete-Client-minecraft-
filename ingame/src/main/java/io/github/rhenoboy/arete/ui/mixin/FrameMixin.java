package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.draw.MenuLetters;
import io.github.rhenoboy.arete.ui.photos.Photos;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells when the game is drawing, so names in the world and your screen while you play keep their letters. */
@Mixin(GameRenderer.class)
abstract class FrameMixin {
    @Inject(method = {"extract", "render"}, at = @At("HEAD"))
    private void arete$start(CallbackInfo info) {
        MenuLetters.frame(true);
    }

    @Inject(method = {"extract", "render"}, at = @At("RETURN"))
    private void arete$end(CallbackInfo info) {
        MenuLetters.frame(false);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void arete$photo(CallbackInfo info) {
        Photos.frame();
    }
}
