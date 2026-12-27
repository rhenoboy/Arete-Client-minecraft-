package io.github.rhenoboy.arete.ui.mods;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import io.github.rhenoboy.arete.ui.AreteUi;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Asks the launcher to turn mods on or off. Only the launcher can, because Windows locks the files of the running game.
 * It writes mods.json before the game starts, and reads switch.json when the game has stopped.
 */
public final class Launcher {
    private static final Gson GSON = new Gson();
    private static final Path FOLDER = folder();
    private static final Listed LISTED = read();
    private static final Map<String, Boolean> WANTED = new HashMap<>();

    /** A mod as the launcher knows it, also when it is off. */
    public record Known(String key, List<String> ids, String name, String description, boolean enabled, boolean locked, String icon) {
        public boolean wanted() {
            return WANTED.getOrDefault(this.key, this.enabled);
        }

        public void want(boolean on) {
            WANTED.put(this.key, on);
            save();
        }
    }

    private record Listed(int version, long cluster, List<Known> mods) {
    }

    private Launcher() {
    }

    private static Path folder() {
        String folder = System.getProperty("arete.dir", "");
        try {
            return folder.isEmpty() ? null : Path.of(folder);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static Listed read() {
        Listed none = new Listed(1, 0, List.of());
        if (FOLDER == null) {
            return none;
        }
        try {
            Listed listed = GSON.fromJson(Files.readString(FOLDER.resolve("mods.json")), Listed.class);
            if (listed == null || listed.version != 1 || listed.mods == null) {
                return none;
            }
            return new Listed(1, listed.cluster, listed.mods.stream()
                .filter(mod -> mod != null && mod.key != null && mod.ids != null && mod.name != null).toList());
        } catch (IOException | JsonParseException e) {
            AreteUi.LOG.warn("The launcher's list of mods can't be read", e);
            return none;
        }
    }

    public static List<Known> mods() {
        return LISTED.mods;
    }

    /** How many mods will be different after a restart. */
    public static int changes() {
        return (int) LISTED.mods.stream().filter(mod -> mod.wanted() != mod.enabled).count();
    }

    private static void save() {
        Map<String, Boolean> with = new LinkedHashMap<>();
        for (Known mod : LISTED.mods) {
            if (mod.wanted() != mod.enabled) {
                with.put(mod.key, mod.wanted());
            }
        }
        try {
            // In one step, so the launcher never finds half a file
            Path half = FOLDER.resolve("switch.json.new");
            Files.writeString(half, GSON.toJson(Map.of("version", 1, "cluster", LISTED.cluster, "switch", with)));
            Files.move(half, FOLDER.resolve("switch.json"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not tell the launcher which mods to switch", e);
        }
    }
}
