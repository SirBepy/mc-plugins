package dev.sirbepy.mc.almanac.model;

import java.util.List;

/** A named group of pieces; owning every one of them switches the set's bonus on. */
public record PieceSet(String id, String name, Category category, String bonus, List<Piece> pieces) {

    public PieceSet {
        pieces = List.copyOf(pieces);
    }
}
