package dev.sirbepy.mc.treemod;

import java.util.List;

/**
 * The geometry and colour rules of {@link AlmanacScreen} in local (unscaled) panel coordinates, kept
 * free of Minecraft types so the hit-testing is unit-testable. The set list is the base class's row
 * column; the tab strip and the piece list are the two other hit regions defined here.
 */
final class AlmanacLayout {

    static final int W = 380;
    static final int TITLE_Y = 10;
    static final int TABS_Y = 24, TAB_H = 16, TAB_GAP = 4;
    static final int BODY_TOP = 48;
    static final int SET_X = 12, SET_W = 130, SET_H = 24, SET_GAP = 4;
    static final int PIECE_X = SET_X + SET_W + 8, PIECE_W = W - 12 - PIECE_X;
    static final int BONUS_H = 14;
    static final int PIECE_H = 24, PIECE_GAP = 2;
    static final int BOTTOM_PAD = 8;
    /** Two hint lines: the chest menu's Titles and Auras button and trading have no button here, so the commands are named. */
    static final int FOOTER_LINE_H = 10, FOOTER_H = 2 * FOOTER_LINE_H + 4;

    static final int LEGENDARY = 0xFFFF5555, EPIC = 0xFFFFAA00, RARE = 0xFFFF55FF, UNCOMMON = 0xFF55FFFF,
            COMMON = 0xFFFFFFFF;
    /** Locked pieces are greyed regardless of tier: the tier colour alone would hint at what they are. */
    static final int LOCKED = 0xFF777777;

    private AlmanacLayout() {
    }

    /** The panel is as tall as the busiest set list or piece list anywhere, so switching tab or set never resizes it. */
    static int height(AlmanacData data) {
        int sets = 0, pieces = 0;
        for (AlmanacData.Category category : data.categories()) {
            sets = Math.max(sets, category.sets().size());
            for (AlmanacData.PieceSet set : category.sets()) pieces = Math.max(pieces, set.pieces().size());
        }
        int setsHeight = sets * (SET_H + SET_GAP);
        int piecesHeight = BONUS_H + pieces * (PIECE_H + PIECE_GAP);
        return BODY_TOP + Math.max(setsHeight, piecesHeight) + FOOTER_H + BOTTOM_PAD;
    }

    /** Top of the footer hint block: it ends {@link #BOTTOM_PAD} above the panel's bottom edge. */
    static int footerY(int panelHeight) {
        return panelHeight - BOTTOM_PAD - FOOTER_H + 4;
    }

    static int tabWidth(int tabCount) {
        return tabCount <= 0 ? 0 : (W - 2 * SET_X - (tabCount - 1) * TAB_GAP) / tabCount;
    }

    static int tabX(int index, int tabCount) {
        return SET_X + index * (tabWidth(tabCount) + TAB_GAP);
    }

    /** Index of the tab under the point, -1 when none. */
    static int tabAt(double x, double y, int tabCount) {
        if (y < TABS_Y || y >= TABS_Y + TAB_H) return -1;
        for (int i = 0; i < tabCount; i++) {
            int tx = tabX(i, tabCount);
            if (x >= tx && x < tx + tabWidth(tabCount)) return i;
        }
        return -1;
    }

    static int pieceY(int index) {
        return BODY_TOP + BONUS_H + index * (PIECE_H + PIECE_GAP);
    }

    /** Index of the piece row under the point, -1 when none. */
    static int pieceAt(double x, double y, int pieceCount) {
        if (x < PIECE_X || x >= PIECE_X + PIECE_W) return -1;
        for (int i = 0; i < pieceCount; i++) {
            int py = pieceY(i);
            if (y >= py && y < py + PIECE_H) return i;
        }
        return -1;
    }

    /** Keeps a remembered selection valid when the list it indexes is shorter (or empty). */
    static int clamp(int index, int size) {
        return size <= 0 ? 0 : Math.max(0, Math.min(index, size - 1));
    }

    static int tierColor(String tier) {
        if (tier == null) return COMMON;
        return switch (tier) {
            case "legendary" -> LEGENDARY;
            case "epic" -> EPIC;
            case "rare" -> RARE;
            case "uncommon" -> UNCOMMON;
            default -> COMMON;
        };
    }

    /** The colour a piece's name is drawn in: its tier when owned, grey when locked. */
    static int pieceColor(AlmanacData.Piece piece) {
        return piece.count() > 0 ? tierColor(piece.tier()) : LOCKED;
    }

    static List<AlmanacData.PieceSet> setsOf(AlmanacData data, int category) {
        if (data.categories().isEmpty()) return List.of();
        return data.categories().get(clamp(category, data.categories().size())).sets();
    }
}
