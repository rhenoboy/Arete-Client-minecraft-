package io.github.rhenoboy.arete.ui.wear;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Everything a player can wear. The names go to other players, so a name that is out there never changes. */
public enum Piece {
    AURORA_CAPE(Slot.CAPE, new Cape("aurora", false)),
    TIDE_CAPE(Slot.CAPE, new Cape("tide", false)),
    NEBULA_CAPE(Slot.CAPE, new Cape("nebula", false)),
    GILDED_CAPE(Slot.CAPE, new Cape("gilded", false)),
    HALO_WINGS(Slot.WINGS, new Wings("halo", 0.5f, 0.35f, true, false)),
    EMBER_WINGS(Slot.WINGS, new Wings("ember", 0.42f, 0.5f, true, false)),
    BLOSSOM_WINGS(Slot.WINGS, new Wings("blossom", 0.55f, 0.1f, false, false)),
    FROST_WINGS(Slot.WINGS, new Wings("frost", 0.45f, 0.25f, true, false)),
    LAUREL(Slot.HEAD, new Model("laurel", false, Moves::laurel)),
    HORNED_CROWN(Slot.HEAD, new Model("crown", false, Moves::crown)),
    AURORA_BANDANA(Slot.HEAD, new Bandana("aurora")),
    TIDE_BANDANA(Slot.HEAD, new Bandana("tide")),
    NEBULA_BANDANA(Slot.HEAD, new Bandana("nebula")),
    GILDED_BANDANA(Slot.HEAD, new Bandana("gilded")),
    EMBER_DRAGON(Slot.SHOULDER, new Model("dragon", false, Moves::dragon)),
    JELLYFISH(Slot.ABOVE, new Model("jelly", true, Moves::jelly)),
    ORBIT(Slot.AURA, Auras::orbit),
    PETALS(Slot.AURA, Auras::petals),
    FLAMES(Slot.AURA, Auras::flames),
    GLASS_SKIN(Slot.SKIN, new OtherSkin("glass")),
    GLASS_CAPE(Slot.CAPE, new Cape("glass", true)),
    GLASS_WINGS(Slot.WINGS, new Wings("glass", 0.5f, 0.2f, true, true)),
    GLASS_CROWN(Slot.HEAD, new Model("shards", true, Moves::shards)),
    GLASS_KOI(Slot.ABOVE, new Model("koi", true, Moves::koi)),
    GLASS_SHARDS(Slot.AURA, Auras::shards);

    /** Draws a piece on the player. */
    interface Drawer {
        void draw(Frame frame);
    }

    public final Slot slot;
    final Drawer drawer;

    Piece(Slot slot, Drawer drawer) {
        this.slot = slot;
        this.drawer = drawer;
    }

    public String id() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    /** Null for a piece that this version of Arete does not know yet. */
    public static Piece of(String id) {
        return Arrays.stream(values()).filter(piece -> piece.id().equals(id)).findAny().orElse(null);
    }

    public static List<Piece> in(Slot slot) {
        return Arrays.stream(values()).filter(piece -> piece.slot == slot).toList();
    }
}
