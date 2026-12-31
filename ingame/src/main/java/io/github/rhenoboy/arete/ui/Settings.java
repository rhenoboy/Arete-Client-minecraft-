package io.github.rhenoboy.arete.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.rhenoboy.arete.ui.pvp.Pvp;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;

/** What the player chose, saved in config/arete-ui.json. */
public final class Settings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("arete-ui.json");

    /** Arete's own screens. Each one can go back to Minecraft's. */
    public boolean title = true;
    public boolean pause = true;
    public boolean loading = true;
    public boolean travel = true;
    /** The launcher's letters in Minecraft's own menus. */
    public boolean letters = true;
    /** Round buttons in Minecraft's own menus. */
    public boolean round = true;
    /** The Arete logo before the names of Arete players. */
    public boolean logo = true;
    /** Your own name above your head when you look at yourself with F5. */
    public boolean ownName = true;
    /** Friends and the party. Off: your friends don't see you, and nothing is sent. */
    public boolean friends = true;
    /** Things on the screen while you play, by name. */
    public Map<String, Place> hud = new HashMap<>();
    /** The PvP modules. */
    public Pvp pvp = new Pvp();
    /** What has a star in the Mods screen. */
    public Set<String> favourites = new HashSet<>();
    /** What you wear, by the names of {@link io.github.rhenoboy.arete.ui.wear.Piece}. */
    public Set<String> wears = new HashSet<>();
    /** When you last joined a server, by address. */
    public Map<String, Long> servers = new HashMap<>();

    /** Where something is: 0 is the left or top of the screen, 1 the right or bottom. */
    public static final class Place {
        public boolean on;
        public float x;
        public float y;
        public float size = 1;
        /** The dark pill behind it. */
        public boolean glass = true;
        /** Which of {@link io.github.rhenoboy.arete.ui.hud.HudPart#INKS}. */
        public int ink;

        /** For Gson: what an older file does not have keeps its value from here. */
        private Place() {
        }

        public Place(boolean on, float x, float y) {
            this.on = on;
            this.x = x;
            this.y = y;
        }
    }

    static Settings load() {
        try {
            Settings settings = GSON.fromJson(Files.readString(FILE), Settings.class);
            if (settings != null) {
                settings.hud = settings.hud == null ? new HashMap<>() : settings.hud;
                settings.favourites = settings.favourites == null ? new HashSet<>() : settings.favourites;
                settings.wears = settings.wears == null ? new HashSet<>() : settings.wears;
                settings.servers = settings.servers == null ? new HashMap<>() : settings.servers;
                settings.pvp = settings.pvp == null ? new Pvp() : settings.pvp;
                return settings;
            }
        } catch (IOException e) {
            // The first start
        } catch (JsonParseException e) {
            AreteUi.LOG.warn("config/arete-ui.json can't be read, starting fresh", e);
        }
        return new Settings();
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, GSON.toJson(this));
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not save config/arete-ui.json", e);
        }
    }
}
