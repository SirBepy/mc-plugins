package dev.sirbepy.mc.treemod;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Almanac screen's panel size, tab/piece hit-testing and tier colours. */
class AlmanacLayoutTest {

    private static AlmanacData.Piece piece(String tier, int count) {
        return new AlmanacData.Piece("p", "P", tier, count, null, null, false, null);
    }

    private static AlmanacData.PieceSet set(int pieces) {
        List<AlmanacData.Piece> list = new ArrayList<>();
        for (int i = 0; i < pieces; i++) list.add(piece("common", 0));
        return new AlmanacData.PieceSet("s", "S", "", 0, pieces, false, list);
    }

    private static AlmanacData data(int sets, int pieces) {
        List<AlmanacData.PieceSet> list = new ArrayList<>();
        for (int i = 0; i < sets; i++) list.add(set(pieces));
        return new AlmanacData(List.of(new AlmanacData.Category("c", "C", "minecraft:wheat", list)));
    }

    @Test
    void heightFollowsTheLongerColumn() {
        // 6 sets (28 each) beat 3 pieces (14 + 3 * 26)
        assertEquals(AlmanacLayout.BODY_TOP + 6 * 28 + AlmanacLayout.FOOTER_H + AlmanacLayout.BOTTOM_PAD, AlmanacLayout.height(data(6, 3)));
        // 2 sets lose to 8 pieces
        assertEquals(AlmanacLayout.BODY_TOP + 14 + 8 * 26 + AlmanacLayout.FOOTER_H + AlmanacLayout.BOTTOM_PAD, AlmanacLayout.height(data(2, 8)));
    }

    @Test
    void heightUsesTheBusiestCategoryAnywhere() {
        AlmanacData.Category small = new AlmanacData.Category("a", "A", null, List.of(set(1)));
        AlmanacData.Category big = new AlmanacData.Category("b", "B", null, List.of(set(9)));
        assertEquals(AlmanacLayout.height(new AlmanacData(List.of(big))),
                AlmanacLayout.height(new AlmanacData(List.of(small, big))));
    }

    @Test
    void theFooterHintSitsInsideThePanelBelowTheLastRow() {
        AlmanacData tall = data(6, 3);
        AlmanacData deep = data(2, 8);
        int lastSetBottom = AlmanacLayout.BODY_TOP + 6 * (AlmanacLayout.SET_H + AlmanacLayout.SET_GAP) - AlmanacLayout.SET_GAP;
        int lastPieceBottom = AlmanacLayout.pieceY(7) + AlmanacLayout.PIECE_H;
        assertTrue(AlmanacLayout.footerY(AlmanacLayout.height(tall)) >= lastSetBottom);
        assertTrue(AlmanacLayout.footerY(AlmanacLayout.height(deep)) >= lastPieceBottom);
        for (AlmanacData data : List.of(tall, deep, new AlmanacData(List.of()))) {
            int height = AlmanacLayout.height(data);
            int footerBottom = AlmanacLayout.footerY(height) + 2 * AlmanacLayout.FOOTER_LINE_H;
            assertTrue(footerBottom <= height - AlmanacLayout.BOTTOM_PAD / 2, "both hint lines end inside the panel");
        }
    }

    @Test
    void emptyDataStillHasAPanel() {
        assertEquals(AlmanacLayout.BODY_TOP + AlmanacLayout.BONUS_H + AlmanacLayout.FOOTER_H + AlmanacLayout.BOTTOM_PAD,
                AlmanacLayout.height(new AlmanacData(List.of())));
    }

    @Test
    void tabsSplitTheWidthAndHitTest() {
        int n = 3, tw = AlmanacLayout.tabWidth(n);
        assertEquals(AlmanacLayout.SET_X, AlmanacLayout.tabX(0, n));
        assertEquals(AlmanacLayout.SET_X + tw + AlmanacLayout.TAB_GAP, AlmanacLayout.tabX(1, n));
        int y = AlmanacLayout.TABS_Y + 2;
        assertEquals(0, AlmanacLayout.tabAt(AlmanacLayout.tabX(0, n) + 1, y, n));
        assertEquals(2, AlmanacLayout.tabAt(AlmanacLayout.tabX(2, n) + tw - 1, y, n));
        // the gap between tabs, the row above and below, and left of the first tab are misses
        assertEquals(-1, AlmanacLayout.tabAt(AlmanacLayout.tabX(0, n) + tw + 1, y, n));
        assertEquals(-1, AlmanacLayout.tabAt(AlmanacLayout.tabX(0, n) + 1, AlmanacLayout.TABS_Y - 1, n));
        assertEquals(-1, AlmanacLayout.tabAt(AlmanacLayout.tabX(0, n) + 1, AlmanacLayout.TABS_Y + AlmanacLayout.TAB_H, n));
        assertEquals(-1, AlmanacLayout.tabAt(AlmanacLayout.SET_X - 1, y, n));
        assertEquals(-1, AlmanacLayout.tabAt(20, y, 0));
    }

    @Test
    void tabsStayInsideThePanel() {
        for (int n = 1; n <= 6; n++) {
            int last = AlmanacLayout.tabX(n - 1, n) + AlmanacLayout.tabWidth(n);
            assertTrue(last <= AlmanacLayout.W - AlmanacLayout.SET_X);
        }
    }

    @Test
    void pieceRowsHitTestOnlyInsideTheirColumn() {
        int x = AlmanacLayout.PIECE_X + 5;
        assertEquals(0, AlmanacLayout.pieceAt(x, AlmanacLayout.pieceY(0), 3));
        assertEquals(0, AlmanacLayout.pieceAt(x, AlmanacLayout.pieceY(0) + AlmanacLayout.PIECE_H - 1, 3));
        assertEquals(-1, AlmanacLayout.pieceAt(x, AlmanacLayout.pieceY(0) + AlmanacLayout.PIECE_H, 3));
        assertEquals(2, AlmanacLayout.pieceAt(x, AlmanacLayout.pieceY(2), 3));
        assertEquals(-1, AlmanacLayout.pieceAt(x, AlmanacLayout.pieceY(3), 3));
        assertEquals(-1, AlmanacLayout.pieceAt(AlmanacLayout.PIECE_X - 1, AlmanacLayout.pieceY(0), 3));
        assertEquals(-1, AlmanacLayout.pieceAt(AlmanacLayout.PIECE_X + AlmanacLayout.PIECE_W, AlmanacLayout.pieceY(0), 3));
        // the bonus line above the first row is not a piece
        assertEquals(-1, AlmanacLayout.pieceAt(x, AlmanacLayout.BODY_TOP + 1, 3));
    }

    @Test
    void columnsDoNotOverlapAndFitThePanel() {
        assertTrue(AlmanacLayout.SET_X + AlmanacLayout.SET_W < AlmanacLayout.PIECE_X);
        assertEquals(AlmanacLayout.W - 12, AlmanacLayout.PIECE_X + AlmanacLayout.PIECE_W);
    }

    @Test
    void clampKeepsSelectionsValid() {
        assertEquals(0, AlmanacLayout.clamp(5, 0));
        assertEquals(2, AlmanacLayout.clamp(5, 3));
        assertEquals(0, AlmanacLayout.clamp(-1, 3));
        assertEquals(1, AlmanacLayout.clamp(1, 3));
    }

    @Test
    void setsOfFollowsTheCategoryAndClamps() {
        AlmanacData two = new AlmanacData(List.of(
                new AlmanacData.Category("a", "A", null, List.of(set(1))),
                new AlmanacData.Category("b", "B", null, List.of(set(1), set(2)))));
        assertEquals(1, AlmanacLayout.setsOf(two, 0).size());
        assertEquals(2, AlmanacLayout.setsOf(two, 1).size());
        assertEquals(2, AlmanacLayout.setsOf(two, 9).size());
        assertEquals(0, AlmanacLayout.setsOf(new AlmanacData(List.of()), 0).size());
    }

    @Test
    void tierColoursMatchTheChestMenuAndLockedIsGrey() {
        assertEquals(AlmanacLayout.LEGENDARY, AlmanacLayout.tierColor("legendary"));
        assertEquals(AlmanacLayout.EPIC, AlmanacLayout.tierColor("epic"));
        assertEquals(AlmanacLayout.RARE, AlmanacLayout.tierColor("rare"));
        assertEquals(AlmanacLayout.UNCOMMON, AlmanacLayout.tierColor("uncommon"));
        assertEquals(AlmanacLayout.COMMON, AlmanacLayout.tierColor("common"));
        assertEquals(AlmanacLayout.COMMON, AlmanacLayout.tierColor("something-new"));
        assertEquals(AlmanacLayout.COMMON, AlmanacLayout.tierColor(null));
        assertEquals(AlmanacLayout.EPIC, AlmanacLayout.pieceColor(piece("epic", 1)));
        assertEquals(AlmanacLayout.LOCKED, AlmanacLayout.pieceColor(piece("epic", 0)));
    }
}
