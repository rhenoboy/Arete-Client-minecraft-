package io.github.rhenoboy.arete.ui.wear;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Pose;

/** What each player wears and does right now. Only used on the game's own thread. */
public final class Wear {
    private static final Map<UUID, Wear> PLAYERS = new HashMap<>();
    private static final float LIFT = 0.12f;

    private final Map<Slot, Piece> pieces = new EnumMap<>(Slot.class);
    private Emote emote;
    private double since;
    private double until = Double.MAX_VALUE;
    /** 0 on the ground, 1 in the air. */
    private float air;
    private float lastAge;

    private Wear() {
    }

    public static Wear of(UUID player) {
        return PLAYERS.computeIfAbsent(player, id -> new Wear());
    }

    /** Puts a piece on, in the place of what was there. */
    public void put(Piece piece) {
        this.pieces.put(piece.slot, piece);
    }

    public void clear() {
        this.pieces.clear();
    }

    public void emote(Emote emote) {
        this.emote = emote;
        this.since = now();
        this.until = emote.loops() ? Double.MAX_VALUE : this.since + emote.seconds();
    }

    /** Goes back to standing in a moment. */
    public void stop() {
        this.until = Math.min(this.until, now() + Emote.BLEND);
    }

    private static double now() {
        return System.nanoTime() / 1e9;
    }

    /** Writes down how this player looks in this frame. */
    public static void extract(Avatar player, AvatarRenderState state) {
        Look look = ((Carrier) state).arete$look();
        float age = state.ageInTicks;
        Wear wear = PLAYERS.get(player.getUUID());
        look.pieces = Map.of();
        look.emote = null;
        if (wear == null) {
            return;
        }
        float passed = Math.clamp(age - wear.lastAge, 0, 5);
        wear.lastAge = age;
        boolean flies = !player.onGround() && !player.isPassenger() && !player.isInWater();
        wear.air = Mth.lerp(1 - (float) Math.exp(-LIFT * passed), wear.air, flies ? 1 : 0);
        look.pieces = wear.pieces;
        state.showCape &= !wear.pieces.containsKey(Slot.CAPE);
        look.air = wear.air;
        double now = now();
        if (wear.emote != null && now >= wear.until) {
            wear.emote = null;
        }
        if (wear.emote != null && !state.isFallFlying && state.swimAmount == 0 && !state.isPassenger && !state.hasPose(Pose.SLEEPING)) {
            look.emote = wear.emote;
            look.time = (float) (now - wear.since);
            float in = (float) Math.min(1, look.time / Emote.BLEND), out = (float) Math.min(1, (wear.until - now) / Emote.BLEND);
            float weight = Math.min(in, out);
            look.weight = weight * weight * (3 - 2 * weight);
        }
    }

    /** One frame of it, kept with what Minecraft remembers of the player for drawing. */
    public static final class Look {
        Map<Slot, Piece> pieces = Map.of();
        float air;
        Emote emote;
        float time;
        float weight;
    }

    /** Minecraft's own state of a player, which carries a {@link Look}. */
    public interface Carrier {
        Look arete$look();
    }
}
