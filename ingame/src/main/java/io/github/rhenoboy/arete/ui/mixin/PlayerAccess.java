package io.github.rhenoboy.arete.ui.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Player.class)
public interface PlayerAccess {
    @Invoker("canCriticalAttack")
    boolean arete$canCrit(Entity entity);
}
