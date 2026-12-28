package io.github.rhenoboy.arete.ui.mods;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Settings;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import io.github.rhenoboy.arete.ui.music.Music;
import io.github.rhenoboy.arete.ui.party.Social;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.screens.Screen;

/** Something with a card in the Mods screen: a part of Arete or an installed mod. */
public abstract class Entry {
    public enum Kind {
        SCREEN, LOOK, MOD, HELPER
    }

    public final String id;
    public final String name;
    public final Kind kind;

    Entry(String id, String name, Kind kind) {
        this.id = id;
        this.name = name;
        this.kind = kind;
    }

    public abstract String about();

    /** Version and makers. */
    public String made() {
        return null;
    }

    public abstract boolean isOn();

    public abstract boolean canSwitch();

    public abstract void flip();

    /** Why it can't be switched, or what happens after switching. */
    public String note() {
        return null;
    }

    public boolean hasSettings() {
        return false;
    }

    public Screen settings(Screen parent) {
        return parent;
    }

    public boolean isFavourite() {
        return AreteUi.SETTINGS.favourites.contains(this.id);
    }

    public void star() {
        var all = AreteUi.SETTINGS.favourites;
        if (!all.remove(this.id)) {
            all.add(this.id);
        }
        AreteUi.SETTINGS.save();
    }

    /** A part of Arete. It listens at once. */
    public static final class Own extends Entry {
        public final String card;
        public final HudPart part;
        private final BooleanSupplier on;
        private final Runnable flip;

        private Own(String card, HudPart part, BooleanSupplier on, Runnable flip) {
            super("arete/" + card, Words.get("arete.card." + card), part != null ? Kind.SCREEN : Kind.LOOK);
            this.card = card;
            this.part = part;
            this.on = on;
            this.flip = flip;
        }

        @Override
        public String about() {
            return Words.get("arete.card." + this.card + ".about");
        }

        @Override
        public boolean isOn() {
            return this.on.getAsBoolean();
        }

        @Override
        public boolean canSwitch() {
            return true;
        }

        @Override
        public void flip() {
            this.flip.run();
            AreteUi.SETTINGS.save();
        }
    }

    /** Everything, in the order of the cards. */
    public static List<Entry> all() {
        List<Entry> all = new ArrayList<>();
        for (HudPart part : HudPart.values()) {
            if (!part.exists()) {
                continue;
            }
            all.add(new Own(part.id(), part, () -> part.place().on, () -> part.place().on ^= true));
        }
        all.addAll(Installed.list());
        Settings settings = AreteUi.SETTINGS;
        if (Social.exists()) {
            all.add(new Own("friends", null, () -> settings.friends, () -> settings.friends ^= true));
        }
        if (Music.exists()) {
            // The words follow the song, so they need the player
            all.add(new Own("lyrics", null, () -> settings.lyrics && HudPart.MUSIC.isOn(), () -> {
                settings.lyrics = !(settings.lyrics && HudPart.MUSIC.isOn());
                HudPart.MUSIC.place().on |= settings.lyrics;
            }));
        }
        all.add(new Own("title", null, () -> settings.title, () -> settings.title ^= true));
        all.add(new Own("pause", null, () -> settings.pause, () -> settings.pause ^= true));
        all.add(new Own("loading", null, () -> settings.loading, () -> settings.loading ^= true));
        all.add(new Own("travel", null, () -> settings.travel, () -> settings.travel ^= true));
        all.add(new Own("logo", null, () -> settings.logo, () -> settings.logo ^= true));
        all.add(new Own("own_name", null, () -> settings.ownName, () -> settings.ownName ^= true));
        all.add(new Own("round", null, () -> settings.round, () -> settings.round ^= true));
        all.add(new Own("letters", null, () -> settings.letters, () -> settings.letters ^= true));
        return all;
    }
}
