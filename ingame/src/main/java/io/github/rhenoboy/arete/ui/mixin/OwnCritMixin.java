package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.pvp.Fights;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The stars that your own game already shows before the server answers. */
@Mixin(LocalPlayer.class)
abstract class OwnCritMixin {
    @Inject(method = "crit", at = @At("HEAD"), cancellable = true)
    private void arete$crit(Entity entity, CallbackInfo info) {
        if (Fights.clean(entity, true)) {
            info.cancel();
        }
    }

    @Inject(method = "magicCrit", at = @At("HEAD"), cancellable = true)
    private void arete$magic(Entity entity, CallbackInfo info) {
        if (Fights.clean(entity, false)) {
            info.cancel();
        }
    }
}
