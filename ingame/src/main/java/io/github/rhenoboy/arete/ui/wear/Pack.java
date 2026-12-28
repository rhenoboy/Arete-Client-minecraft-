package io.github.rhenoboy.arete.ui.wear;

import java.util.List;
import java.util.Locale;

/** Pieces that belong together, to put on at once. Every piece also works without the others. */
public enum Pack {
    GLASS(Piece.GLASS_SKIN, Piece.GLASS_CAPE, Piece.GLASS_WINGS, Piece.GLASS_CROWN, Piece.GLASS_KOI, Piece.GLASS_SHARDS),
    DRAGON(Piece.DRAGON_CAPE, Piece.DRAGON_WINGS, Piece.DRAGON_HORNS, Piece.BABY_DRAGON, Piece.DRAGON_FIRE);

    public final List<Piece> pieces;

    Pack(Piece... pieces) {
        this.pieces = List.of(pieces);
    }

    public String id() {
        return this.name().toLowerCase(Locale.ROOT) + "_pack";
    }

    /** If you wear all of it. */
    public boolean isOn() {
        return this.pieces.stream().allMatch(piece -> Mine.wear().in(piece.slot) == piece);
    }
}
