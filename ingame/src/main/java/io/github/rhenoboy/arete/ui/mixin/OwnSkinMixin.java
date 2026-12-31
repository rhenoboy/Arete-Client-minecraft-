package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.rhenoboy.arete.ui.wear.Skins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shows a skin that you just put on, without starting the game again. */
@Mixin(AbstractClientPlayer.class)
abstract class OwnSkinMixin {
    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin arete$skin(PlayerSkin skin) {
        return (Object) this == Minecraft.getInstance().player ? Skins.own(skin) : skin;
    }
}
