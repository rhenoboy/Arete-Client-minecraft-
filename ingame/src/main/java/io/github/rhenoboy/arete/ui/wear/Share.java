package io.github.rhenoboy.arete.ui.wear;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import io.github.rhenoboy.arete.ui.party.Social;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Lets other players with Arete see what you wear and do, and you what they do. The names of the pieces go through the
 * service (`service/src/social.js`), between games that both see the other player.
 */
public final class Share {
    /** In milliseconds. The service allows 120 messages a minute. */
    private static final long SAY_WAITS = 1000;
    private static final long NEAR_WAITS = 2000;
    /** The service takes no more. */
    private static final int MOST_NEAR = 100;

    /** What the service knows about you. */
    private static Said said = Said.NOTHING;
    private static Set<UUID> near = Set.of();
    /** Those near you of whom the service said something: they play with Arete. */
    private static final Set<UUID> USERS = new HashSet<>();
    private static long nextSay;
    private static long nextNear;

    private record Said(List<Piece> pieces, Emote emote, double since) {
        private static final Said NOTHING = new Said(List.of(), null, 0);

        static Said now(Wear wear) {
            Emote emote = wear.emote();
            return new Said(List.copyOf(wear.pieces().values()), emote, emote != null ? wear.since() : 0);
        }

        JsonObject message() {
            JsonObject message = new JsonObject();
            message.addProperty("do", "wear");
            JsonArray names = new JsonArray();
            this.pieces.forEach(piece -> names.add(piece.id()));
            message.add("pieces", names);
            if (this.emote != null) {
                message.addProperty("emote", this.emote.id());
            } else {
                message.add("emote", JsonNull.INSTANCE);
            }
            return message;
        }
    }

    private Share() {
    }

    /** Whether this player is near and plays with Arete too. */
    public static boolean uses(UUID player) {
        return USERS.contains(player);
    }

    /** A new connection, on which the service knows nothing yet. */
    public static void start() {
        said = Said.NOTHING;
        near.forEach(Wear::forget);
        near = Set.of();
        USERS.clear();
        nextSay = nextNear = 0;
    }

    static void tick() {
        if (!Social.shares()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now >= nextSay) {
            Said wear = Said.now(Mine.wear());
            if (!wear.equals(said)) {
                said = wear;
                nextSay = now + SAY_WAITS;
                Social.share(wear.message());
            }
        }
        if (now >= nextNear) {
            nextNear = now + NEAR_WAITS;
            Set<UUID> around = around();
            if (!around.equals(near)) {
                near.stream().filter(player -> !around.contains(player)).forEach(Wear::forget);
                near = around;
                USERS.retainAll(near);
                JsonObject message = new JsonObject();
                message.addProperty("do", "near");
                JsonArray players = new JsonArray();
                around.forEach(player -> players.add(player.toString()));
                message.add("players", players);
                Social.share(message);
            }
        }
    }

    /** The players that you see, the closest ones when there are too many. */
    private static Set<UUID> around() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return Set.of();
        }
        return new HashSet<>(mc.level.players().stream()
            // Servers give their puppets version 2
            .filter(player -> player != mc.player && player.getUUID().version() != 2)
            .sorted(Comparator.comparingDouble(player -> player.distanceToSqr(mc.player)))
            .limit(MOST_NEAR).map(Entity::getUUID).toList());
    }

    /** Someone near wears or does something else. */
    public static void hear(JsonObject players) {
        for (String id : players.keySet()) {
            UUID player = UUID.fromString(id);
            if (!near.contains(player)) {
                continue;
            }
            USERS.add(player);
            JsonObject message = players.getAsJsonObject(id);
            Wear wear = Wear.of(player);
            wear.clear();
            for (var name : message.getAsJsonArray("pieces")) {
                // A newer Arete can have pieces that this one does not know
                Piece piece = Piece.of(name.getAsString());
                if (piece != null) {
                    wear.put(piece);
                }
            }
            Emote emote = message.get("emote").isJsonNull() ? null : Emote.of(message.get("emote").getAsString());
            if (emote == null) {
                wear.stop();
            } else if (wear.emote() != emote) {
                wear.emote(emote);
            }
        }
    }
}
