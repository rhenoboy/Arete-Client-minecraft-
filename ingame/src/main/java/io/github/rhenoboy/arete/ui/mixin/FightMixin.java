package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.rhenoboy.arete.ui.pvp.Burst;
import io.github.rhenoboy.arete.ui.pvp.Fights;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What the server tells about a fight. */
@Mixin(ClientPacketListener.class)
abstract class FightMixin {
    @Shadow
    private ClientLevel level;

    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void arete$hurt(ClientboundDamageEventPacket packet, CallbackInfo info) {
        Entity entity = this.level.getEntity(packet.entityId());
        if (entity != null) {
            Fights.hurt(entity, packet.getSource(this.level));
        }
    }

    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void arete$event(ClientboundEntityEventPacket packet, CallbackInfo info) {
        Entity entity = packet.getEntity(this.level);
        if (entity != null) {
            Fights.event(entity, packet.getEventId());
        }
    }

    @WrapWithCondition(method = "handleEntityEvent", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/particle/ParticleEngine;createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V"))
    private boolean arete$totem(ParticleEngine engine, Entity entity, ParticleOptions particle, int time) {
        var effect = Burst.TOTEM.mine();
        return !(effect.on && effect.clean);
    }

    @WrapWithCondition(method = "handleAnimate", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/particle/ParticleEngine;createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V"))
    private boolean arete$stars(ParticleEngine engine, Entity entity, ParticleOptions particle) {
        return !Fights.clean(entity, particle == net.minecraft.core.particles.ParticleTypes.CRIT);
    }

    @Inject(method = "handleItemCooldown", at = @At("TAIL"))
    private void arete$cooldown(ClientboundCooldownPacket packet, CallbackInfo info) {
        Fights.cooldown(packet.cooldownGroup(), packet.duration());
    }

    @org.spongepowered.asm.mixin.Unique
    private boolean arete$clean;

    /** The puffs of the blocks around it, always after the cloud itself. */
    @WrapWithCondition(method = "handleExplosion", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/multiplayer/ClientLevel;trackExplosionEffects(Lnet/minecraft/world/phys/Vec3;FILnet/minecraft/util/random/WeightedList;)V"))
    private boolean arete$puffs(ClientLevel level, Vec3 at, float power, int blocks, WeightedList<?> particles) {
        return !this.arete$clean;
    }

    //#if 26.4
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;explosionParticle()Ljava/util/Optional;"))
    private <T> java.util.Optional<T> arete$cloud(java.util.Optional<T> cloud, @Local(argsOnly = true) ClientboundExplodePacket packet) {
        this.arete$clean = Fights.explosion(packet.center(), packet.radius());
        return this.arete$clean ? java.util.Optional.empty() : cloud;
    }
    //#else
    //$ @WrapWithCondition(method = "handleExplosion", at = @At(value = "INVOKE",
    //$     target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    //$ private boolean arete$cloud(ClientLevel level, ParticleOptions particle, double x, double y, double z, double a, double b, double c,
    //$                             @Local(argsOnly = true) ClientboundExplodePacket packet) {
    //$     this.arete$clean = Fights.explosion(packet.center(), packet.radius());
    //$     return !this.arete$clean;
    //$ }
    //#endif
}
