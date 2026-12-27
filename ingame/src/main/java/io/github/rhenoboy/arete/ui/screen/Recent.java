package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelStorageException;
import net.minecraft.world.level.storage.LevelSummary;

/** A world or a server you can go back to. */
public final class Recent {
    public final String name;
    public final long time;
    /** The folder of a world, or null for a server. */
    public final String world;
    public final ServerData server;
    private Pixels icon;
    private Identifier round;
    private int roundSize;

    private Recent(String name, long time, String world, ServerData server, Pixels icon) {
        this.name = name;
        this.time = time;
        this.world = world;
        this.server = server;
        this.icon = icon;
    }

    /** The worlds and servers you used last, newest first. The disk is read beside the game. */
    static CompletableFuture<List<Recent>> load(Minecraft mc, int most) {
        List<Recent> servers = new ArrayList<>();
        if (mc.allowsMultiplayer()) {
            ServerList list = new ServerList(mc);
            list.load();
            for (int i = 0; i < list.size(); i++) {
                servers.add(ofServer(list.get(i)));
            }
        }
        CompletableFuture<List<LevelSummary>> worlds;
        try {
            var source = mc.getLevelSource();
            worlds = source.loadLevelSummaries(source.findLevelCandidates());
        } catch (LevelStorageException e) {
            AreteUi.LOG.warn("Could not look for worlds", e);
            worlds = CompletableFuture.completedFuture(List.of());
        }
        return worlds.exceptionally(e -> List.of()).thenApplyAsync(summaries -> {
            List<Recent> all = new ArrayList<>(servers);
            summaries.stream().filter(LevelSummary::primaryActionActive).sorted().limit(most)
                .forEach(summary -> all.add(new Recent(summary.getLevelName(), summary.getLastPlayed(),
                    summary.getLevelId(), null, read(summary.getIcon()))));
            all.sort(Comparator.comparingLong((Recent recent) -> recent.time).reversed());
            return List.copyOf(all.subList(0, Math.min(most, all.size())));
        });
    }

    static Recent ofServer(ServerData server) {
        long time = AreteUi.SETTINGS.servers.getOrDefault(server.ip, 0L);
        return new Recent(server.name, time, null, server, decode(server.getIconBytes()));
    }

    static Recent ofWorld(String name, Path icon) {
        return new Recent(name, 0, name, null, read(icon));
    }

    private static Pixels read(Path icon) {
        try {
            return icon != null && Files.isRegularFile(icon) ? decode(Files.readAllBytes(icon)) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static Pixels decode(byte[] file) {
        try {
            return file == null ? null : Pixels.decode(file);
        } catch (IOException e) {
            return null;
        }
    }

    /** A server tells its icon when it answers. */
    void refreshIcon() {
        if (this.icon == null && this.server != null) {
            this.icon = decode(this.server.getIconBytes());
        }
    }

    /** The icon as a round picture, or null if there is none. */
    Identifier icon(int size) {
        if (this.icon != null && this.roundSize != size) {
            this.close();
            this.round = Textures.upload(this.icon.scaled(size, size).round(), false);
            this.roundSize = size;
        }
        return this.round;
    }

    void close() {
        Textures.release(this.round);
        this.round = null;
        this.roundSize = 0;
    }

    /** "2 hours ago" */
    static Component ago(long time) {
        long minutes = Math.max(0, (System.currentTimeMillis() - time) / 60_000);
        if (minutes < 1) {
            return Words.of("arete.ago.now");
        }
        String unit = minutes < 60 ? "minute" : minutes < 60 * 24 ? "hour" : "day";
        long count = minutes < 60 ? minutes : minutes < 60 * 24 ? minutes / 60 : minutes / (60 * 24);
        return Words.of("arete.ago." + unit + (count == 1 ? "" : "s"), count);
    }
}
