package io.github.rhenoboy.arete.ui.party;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

/** Asks Minecraft for the names and skins of players. The service only knows their ids. */
public final class Names {
    private static final long AGAIN = 60_000;
    /** One question at a time, Mojang does not like many at once. */
    private static final ExecutorService ASKING = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("Arete names").factory());
    private static final Map<UUID, Someone> KNOWN = new HashMap<>();

    private Names() {
    }

    private static final class Someone {
        private GameProfile profile;
        private Supplier<PlayerSkin> skin;
        private boolean asking;
        private long asked;
    }

    private static Someone of(UUID player) {
        Someone someone = KNOWN.computeIfAbsent(player, id -> new Someone());
        long now = System.currentTimeMillis();
        if (someone.profile == null && !someone.asking && now - someone.asked > AGAIN) {
            someone.asking = true;
            someone.asked = now;
            var resolver = Minecraft.getInstance().services().profileResolver();
            CompletableFuture.supplyAsync(() -> resolver.fetchById(player), ASKING)
                .exceptionally(e -> Optional.empty())
                .thenAcceptAsync(profile -> {
                    someone.asking = false;
                    profile.ifPresent(found -> learn(someone, found));
                }, Minecraft.getInstance());
        }
        return someone;
    }

    private static void learn(Someone someone, GameProfile profile) {
        someone.profile = profile;
        someone.skin = Minecraft.getInstance().getSkinManager().createLookup(profile, false);
    }

    /** The name, or "..." until Mojang answered. */
    public static String name(UUID player) {
        GameProfile profile = of(player).profile;
        return profile == null ? "\u2026" : profile.name();
    }

    /** Everything of the skin, or one of Minecraft's own until Mojang answered. */
    static PlayerSkin look(UUID player) {
        Supplier<PlayerSkin> skin = of(player).skin;
        return skin == null ? DefaultPlayerSkin.get(player) : skin.get();
    }

    /** The skin, or null until Mojang answered. */
    static Identifier skin(UUID player) {
        Supplier<PlayerSkin> skin = of(player).skin;
        return skin == null ? null : skin.get().body().texturePath();
    }

    /** Looks for a player with this name. Gives null when there is none. */
    static void find(String name, Consumer<UUID> then) {
        var resolver = Minecraft.getInstance().services().profileResolver();
        CompletableFuture.supplyAsync(() -> resolver.fetchByName(name), ASKING)
            .exceptionally(e -> Optional.empty())
            .thenAcceptAsync(profile -> {
                profile.ifPresent(found -> learn(KNOWN.computeIfAbsent(found.id(), id -> new Someone()), found));
                then.accept(profile.map(GameProfile::id).orElse(null));
            }, Minecraft.getInstance());
    }
}
