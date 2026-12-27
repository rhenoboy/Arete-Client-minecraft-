package io.github.rhenoboy.arete.ui.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.ui.hud.Clicks;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
abstract class KeyMappingMixin {
    @Inject(method = "click", at = @At("HEAD"))
    private static void arete$count(InputConstants.Key key, CallbackInfo info) {
        Clicks.add(key);
    }
}
