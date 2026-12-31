package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.rhenoboy.arete.ui.hud.Badge;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @ModifyReturnValue(method = "getNameTag", at = @At("RETURN"))
    private Component arete$logo(Component name, Entity entity) {
        if (entity instanceof Player player) {
            return Badge.before(name, player.getUUID());
        }
        return entity instanceof ArmorStand && Badge.names(entity, name) ? Badge.before(name) : name;
    }
}
