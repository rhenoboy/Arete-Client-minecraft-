package io.github.rhenoboy.arete.ui.mods;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import io.github.rhenoboy.arete.ui.AreteUi;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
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
    private static Listed listed = new Listed(1, 0, List.of());
    private static FileTime since;
    private static final Map<String, Boolean> WANTED = new HashMap<>();

    /** A mod as the launcher knows it, also when it is off. */
    public record Known(String key, List<String> ids, String name, String description, boolean enabled, boolean locked, String icon) {
        public Known {
            // Not known for a mod that was never downloaded
            ids = ids == null ? List.of() : ids;
        }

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

    /** Looks if the launcher wrote a newer list. It adds pictures a moment after the start. */
    static boolean refresh() {
        if (FOLDER == null) {
            return false;
        }
        try {
            FileTime now = Files.getLastModifiedTime(FOLDER.resolve("mods.json"));
            if (now.equals(since)) {
                return false;
            }
            since = now;
        } catch (IOException e) {
            return false;
        }
        listed = read();
        return true;
    }

    private static Listed read() {
        Listed none = new Listed(1, 0, List.of());
        try {
            Listed found = GSON.fromJson(Files.readString(FOLDER.resolve("mods.json")), Listed.class);
            if (found == null || found.version != 1 || found.mods == null) {
                return none;
            }
            return new Listed(1, found.cluster, found.mods.stream()
                .filter(mod -> mod != null && mod.key != null && mod.name != null).toList());
        } catch (IOException | JsonParseException e) {
            AreteUi.LOG.warn("The launcher's list of mods can't be read", e);
            return none;
        }
    }

    public static List<Known> mods() {
        return listed.mods;
    }

    /** How many mods will be different after a restart. */
    public static int changes() {
        return (int) listed.mods.stream().filter(mod -> mod.wanted() != mod.enabled).count();
    }

    private static void save() {
        Map<String, Boolean> with = new LinkedHashMap<>();
        for (Known mod : listed.mods) {
            if (mod.wanted() != mod.enabled) {
                with.put(mod.key, mod.wanted());
            }
        }
        try {
            // In one step, so the launcher never finds half a file
            Path half = FOLDER.resolve("switch.json.new");
            Files.writeString(half, GSON.toJson(Map.of("version", 1, "cluster", listed.cluster, "switch", with)));
            Files.move(half, FOLDER.resolve("switch.json"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not tell the launcher which mods to switch", e);
        }
    }
}
