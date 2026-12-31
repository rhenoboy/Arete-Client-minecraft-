package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.mixin.PlayerAccess;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Follows your own fight. It only listens to what the server tells every player, and sends nothing. */
public final class Fights {
    /** An answer of the server that takes longer belongs to something else. */
    private static final long ANSWER = 1000;
    private static final long KILL = 5000;
    /** Of a respawn anchor and a bed. A crystal is found by its place. */
    private static final float ANCHOR = 5;

    private record Swing(long time, boolean crit) {
    }

    private record Gone(long time, Vec3 at) {
    }

    private static final Map<Integer, Swing> SWINGS = new HashMap<>();
    private static final Map<Integer, Long> HURT = new HashMap<>();
    private static final List<Gone> CRYSTALS = new ArrayList<>();
    private static final Map<Identifier, Integer> COOLDOWNS = new HashMap<>();

    /** Your hits in a row, until someone hits you or you stop. */
    private static final long COMBO = 3000;
    private static int combo;
    private static long comboAt;

    private Fights() {
    }

    public static void prepare() {
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            // In your own world the server in the same game asks too
            if (level.isClientSide() && entity instanceof LivingEntity) {
                SWINGS.put(entity.getId(), new Swing(System.currentTimeMillis(), isCrit(player, entity)));
            }
            return InteractionResult.PASS;
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof EndCrystal) {
                CRYSTALS.add(new Gone(System.currentTimeMillis(), entity.position()));
            }
        });
    }

    private static boolean isCrit(Player player, Entity entity) {
        return player.getAttackStrengthScale(0.5f) > 0.9f && ((PlayerAccess) player).arete$canCrit(entity);
    }

    /** Forgets what is too old to matter. */
    public static void tick() {
        Sight.tick();
        long now = System.currentTimeMillis();
        SWINGS.values().removeIf(swing -> now - swing.time > ANSWER);
        HURT.values().removeIf(time -> now - time > KILL);
        CRYSTALS.removeIf(crystal -> now - crystal.time > ANSWER);
    }

    public static void hurt(Entity entity, DamageSource source) {
        var me = Minecraft.getInstance().player;
        if (entity == me && source.getEntity() != null && source.getEntity() != me) {
            combo = 0;
        }
        if (me == null || entity == me || !(entity instanceof LivingEntity)) {
            return;
        }
        Swing swing = SWINGS.remove(entity.getId());
        // A crystal of yours has its own effect. Some servers don't tell who did it, then the swing does
        boolean mine = source.getEntity() == me && (source.getDirectEntity() == me || source.getDirectEntity() instanceof Projectile)
            || source.getEntity() == null && swing != null;
        if (source.getEntity() == me || mine) {
            HURT.put(entity.getId(), System.currentTimeMillis());
        }
        if (mine) {
            // One swing of a sword can hurt more of them, and is still one hit
            if (swing != null || source.getDirectEntity() instanceof Projectile) {
                combo = combo() + 1;
                comboAt = System.currentTimeMillis();
            }
            (swing != null && swing.crit && Burst.CRIT.mine().on ? Burst.CRIT : Burst.HIT).on(entity);
        }
    }

    public static void event(Entity entity, byte event) {
        if (event == EntityEvent.PROTECTED_FROM_DEATH) {
            Burst.TOTEM.on(entity);
        } else if (event == EntityEvent.DEATH && HURT.remove(entity.getId()) != null) {
            Burst.KILL.on(entity);
        }
    }

    public static int combo() {
        return System.currentTimeMillis() - comboAt < COMBO ? combo : 0;
    }

    /** From 1 to 0: how long the combo still counts. */
    static float comboLeft() {
        return Math.clamp(1 - (System.currentTimeMillis() - comboAt) / (float) COMBO, 0, 1);
    }

    /** From 1 to 0, right after a hit. */
    static float comboNew() {
        return Math.clamp(1 - (System.currentTimeMillis() - comboAt) / 220f, 0, 1);
    }

    /** Whether Minecraft's own stars stay away from someone you hit. */
    public static boolean clean(Entity entity, boolean crit) {
        var effect = (crit ? Burst.CRIT : Burst.HIT).mine();
        return effect.on && effect.clean && (SWINGS.containsKey(entity.getId()) || HURT.containsKey(entity.getId()));
    }

    /** Says whether Minecraft's own cloud has to stay away. */
    public static boolean explosion(Vec3 at, float power) {
        var effect = Burst.CRYSTAL.mine();
        if (!effect.on || power != ANCHOR && CRYSTALS.stream().noneMatch(crystal -> crystal.at.distanceToSqr(at) < 4)) {
            return false;
        }
        Burst.CRYSTAL.at(at);
        return effect.clean;
    }

    public static void cooldown(Identifier group, int ticks) {
        COOLDOWNS.put(group, ticks);
    }

    /** How long a cooldown is from start to end, in ticks. An axe takes a shield away for 5 seconds. */
    static int cooldown(Identifier group) {
        return lasts(group, 100);
    }

    static int lasts(Identifier group, int otherwise) {
        return COOLDOWNS.getOrDefault(group, otherwise);
    }
}
