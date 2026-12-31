package io.github.rhenoboy.arete.ui.wear;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Everything a player can wear. The names go to other players, so a name that is out there never changes. */
public enum Piece {
    AURORA_CAPE(Slot.CAPE, new Cape("aurora")),
    TIDE_CAPE(Slot.CAPE, new Cape("tide")),
    NEBULA_CAPE(Slot.CAPE, new Cape("nebula")),
    GILDED_CAPE(Slot.CAPE, new Cape("gilded")),
    HALO_WINGS(Slot.WINGS, new Wings("halo", 0.5f, 0.35f, true)),
    EMBER_WINGS(Slot.WINGS, new Wings("ember", 0.42f, 0.5f, true)),
    BLOSSOM_WINGS(Slot.WINGS, new Wings("blossom", 0.55f, 0.1f, false)),
    FROST_WINGS(Slot.WINGS, new Wings("frost", 0.45f, 0.25f, true)),
    LAUREL(Slot.HEAD, new Model("laurel", Moves::laurel)),
    HORNED_CROWN(Slot.HEAD, new Model("crown", Moves::crown)),
    AURORA_BANDANA(Slot.HEAD, new Bandana("aurora")),
    TIDE_BANDANA(Slot.HEAD, new Bandana("tide")),
    NEBULA_BANDANA(Slot.HEAD, new Bandana("nebula")),
    GILDED_BANDANA(Slot.HEAD, new Bandana("gilded")),
    EMBER_DRAGON(Slot.SHOULDER, new Model("dragon", Moves::dragon)),
    JELLYFISH(Slot.ABOVE, new Model("jelly", Moves::jelly)),
    ORBIT(Slot.AURA, Auras::orbit),
    PETALS(Slot.AURA, Auras::petals),
    FLAMES(Slot.AURA, Auras::flames),
    GLASS_SKIN(Slot.SKIN, new OtherSkin()),
    GLASS_CAPE(Slot.CAPE, Cape.smooth("cape")),
    GLASS_WINGS(Slot.WINGS, new Wings("wings", 0.45f, 0.4f)),
    GLASS_CROWN(Slot.HEAD, Glass::crown),
    GLASS_KOI(Slot.ABOVE, Glass::koi),
    GLASS_SHARDS(Slot.AURA, Glass::drift),
    DRAGON_CAPE(Slot.CAPE, Cape.smooth("dragon_cape")),
    DRAGON_WINGS(Slot.WINGS, new Wings("dragon_wings", 0.38f, 0.5f)),
    DRAGON_HORNS(Slot.HEAD, Dragon::horns),
    BABY_DRAGON(Slot.SHOULDER, Dragon::baby),
    DRAGON_FIRE(Slot.AURA, Dragon::fire);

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
