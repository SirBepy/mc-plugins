package dev.sirbepy.mc.treemod;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The wide board's placement, hit-testing and text rules, free of Minecraft types. */
class BoardLayoutTest {

    private static GuildData.Entry entry(String id, String state, int progress, int goal) {
        return new GuildData.Entry(id, "daily", "Title " + id, "minecraft:stone", "C", progress, goal, false, state,
                35, 14, 1, false, "", "");
    }

    private static GuildData.Board board(int dailies, boolean weekly, boolean bounty, boolean grand, boolean activity,
                                         boolean featured, boolean trial, boolean office) {
        List<GuildData.Entry> list = new ArrayList<>();
        for (int i = 0; i < dailies; i++) list.add(entry("daily" + i, "progress", i, 10));
        return new GuildData.Board("C", 0xFF55FFFF, "Alice", "B", 612, 1000, 31, 45, 40, 2000, 2, 15, 1, 2, office,
                "/warp guild", list, weekly ? entry("weekly", "progress", 3, 20) : null,
                bounty ? entry("bounty", "progress", 2, 6) : null,
                grand ? new GuildData.Grand("grand", "The Great Harvest", "minecraft:hay_block", 1240, 2000, 310, 40,
                        "progress", 150, 30, 3) : null,
                activity ? new GuildData.Activity("activity", "Hunting Season", 3, "2h 5m") : null,
                featured ? entry("featured", "progress", 1, 4) : null,
                trial ? new GuildData.Trial("trial", "Next: B-Rank Adventurer", "locked", 0, 0, "") : null);
    }

    private static BoardLayout.Layout full() {
        return BoardLayout.of(board(5, true, true, true, true, true, true, false));
    }

    private static BoardLayout.Cell cell(BoardLayout.Layout layout, BoardLayout.Kind kind, int index) {
        for (BoardLayout.Cell c : layout.cells()) {
            if (c.kind() == kind && c.index() == index) return c;
        }
        throw new AssertionError("no " + kind + " " + index);
    }

    @Test
    void aMultiPartRowCountsPartsDoneAndASingleTaskRowDoesNot() {
        assertEquals("1/2 done", BoardLayout.partsText(List.of("Weekly contract", "", "- Enter the Trial Chambers: 0 / 1",
                "!- Defeat 8 Breezes: 8 / 8", "Reward: 300 coins")));
        assertEquals("", BoardLayout.partsText(List.of("Daily contract", "", "Task: Mine 24 Coal Ore", "Progress: 3 / 24")));
    }

    @Test
    void aCompactRowsBarGivesWayToReputationBesideTheCoins() {
        int coinsOnly = BoardLayout.compactBarWidth(BoardLayout.LEFT_W, 18, 0);
        int both = BoardLayout.compactBarWidth(BoardLayout.LEFT_W, 18, 48);
        assertEquals(BoardLayout.LEFT_W - 65, coinsOnly, "a short reward leaves the bar its full width");
        assertTrue(both < coinsOnly, "the bar shrinks for the reputation");
        int rewardLeft = BoardLayout.LEFT_W - BoardLayout.ROW_PAD_R - 48 - BoardLayout.REWARD_GAP - 18 - BoardLayout.COIN_ICON_W;
        assertTrue(BoardLayout.ROW_TEXT_X + both < rewardLeft, "the bar ends before the reward starts");
        assertEquals(0, BoardLayout.compactBarWidth(50, 18, 48), "never negative");
        assertEquals("+160 rep", BoardLayout.repText(160));
        assertEquals("", BoardLayout.repText(0));
    }

    @Test
    void everyCellSitsInsideThePanelAndNoTwoOverlap() {
        BoardLayout.Layout layout = full();
        for (BoardLayout.Cell a : layout.cells()) {
            assertTrue(a.x() >= BoardLayout.PAD && a.x() + a.w() <= BoardLayout.W - BoardLayout.PAD, a.kind() + " inside the margins");
            assertTrue(a.y() >= BoardLayout.HEADER_Y && a.y() + a.h() <= layout.height() - BoardLayout.BOTTOM_PAD, a.kind() + " inside the height");
            for (BoardLayout.Cell b : layout.cells()) {
                if (a == b) continue;
                boolean apart = a.x() + a.w() <= b.x() || b.x() + b.w() <= a.x() || a.y() + a.h() <= b.y() || b.y() + b.h() <= a.y();
                assertTrue(apart, a.kind() + " overlaps " + b.kind());
            }
        }
    }

    @Test
    void theTwoColumnsDoNotTouchAndTheRightOneEndsAtTheMargin() {
        assertEquals(BoardLayout.W - BoardLayout.PAD, BoardLayout.RIGHT_X + BoardLayout.RIGHT_W);
        assertEquals(BoardLayout.COL_GAP, BoardLayout.RIGHT_X - (BoardLayout.LEFT_X + BoardLayout.LEFT_W));
    }

    @Test
    void dailiesStackInOrderOnTheLeftWithTheWeeklyBelow() {
        BoardLayout.Layout layout = full();
        int previous = -1;
        for (int i = 0; i < 5; i++) {
            BoardLayout.Cell c = cell(layout, BoardLayout.Kind.DAILY, i);
            assertEquals("daily" + i, c.id());
            assertEquals(BoardLayout.LEFT_X, c.x());
            assertTrue(c.y() > previous);
            previous = c.y();
        }
        assertTrue(cell(layout, BoardLayout.Kind.WEEKLY, 0).y() > previous);
    }

    @Test
    void serverEventsAndThePromotionCardStackOnTheRight() {
        BoardLayout.Layout layout = full();
        BoardLayout.Cell bounty = cell(layout, BoardLayout.Kind.BOUNTY, 0), grand = cell(layout, BoardLayout.Kind.GRAND, 0),
                trial = cell(layout, BoardLayout.Kind.TRIAL, 0);
        assertEquals(BoardLayout.RIGHT_X, bounty.x());
        assertTrue(grand.y() > bounty.y() && trial.y() > grand.y());
    }

    @Test
    void thePanelIsAsTallAsTheLongerColumnPlusTheFooter() {
        BoardLayout.Layout layout = BoardLayout.of(board(5, true, true, true, false, false, true, false));
        int columnsEnd = 0;
        for (BoardLayout.Cell c : layout.cells()) {
            boolean footer = c.kind() == BoardLayout.Kind.COMMISSIONS_BUTTON || c.kind() == BoardLayout.Kind.INFO_BUTTON
                    || c.kind() == BoardLayout.Kind.WARP_HINT;
            if (!footer && c.kind() != BoardLayout.Kind.HEADER) columnsEnd = Math.max(columnsEnd, c.y() + c.h());
        }
        BoardLayout.Cell footer = cell(layout, BoardLayout.Kind.COMMISSIONS_BUTTON, 0);
        // The footer sits a footer gap (plus the column's own trailing gap) under the taller column.
        assertTrue(footer.y() >= columnsEnd + BoardLayout.FOOTER_GAP);
        assertTrue(footer.y() <= columnsEnd + BoardLayout.FOOTER_GAP + BoardLayout.BIG_GAP);
        assertEquals(footer.y() + BoardLayout.BUTTON_H + BoardLayout.BOTTOM_PAD, layout.height());
    }

    @Test
    void aPanelWithNothingOptionalStillHasAHeaderAndTheFooter() {
        BoardLayout.Layout layout = BoardLayout.of(board(0, false, false, false, false, false, false, false));
        assertNotNull(cell(layout, BoardLayout.Kind.HEADER, 0));
        assertNotNull(cell(layout, BoardLayout.Kind.COMMISSIONS_BUTTON, 0));
        assertNotNull(cell(layout, BoardLayout.Kind.INFO_BUTTON, 0));
        assertTrue(layout.height() > BoardLayout.BODY_TOP);
    }

    @Test
    void onlyTheGuildmasterGetsTheOfficeButtonAndOthersGetTheDeskHint() {
        BoardLayout.Layout member = BoardLayout.of(board(5, true, true, true, false, false, true, false));
        BoardLayout.Layout master = BoardLayout.of(board(5, true, true, true, false, false, true, true));
        assertTrue(member.cells().stream().noneMatch(c -> c.kind() == BoardLayout.Kind.OFFICE_BUTTON));
        assertTrue(member.cells().stream().anyMatch(c -> c.kind() == BoardLayout.Kind.WARP_HINT));
        assertEquals("office", cell(master, BoardLayout.Kind.OFFICE_BUTTON, 0).id());
        assertTrue(master.cells().stream().noneMatch(c -> c.kind() == BoardLayout.Kind.WARP_HINT));
    }

    // ---- expanding a card ----

    @Test
    void anOpenDailyGrowsAndPushesTheRestOfItsColumnDownByExactlyThatMuch() {
        GuildData.Board b = board(5, true, true, true, false, false, true, false);
        BoardLayout.Layout closed = BoardLayout.of(b);
        BoardLayout.Layout open = BoardLayout.of(b, "daily1", 40);
        assertEquals(BoardLayout.ROW_H + 40, cell(open, BoardLayout.Kind.DAILY, 1).h());
        assertEquals(cell(closed, BoardLayout.Kind.DAILY, 0).y(), cell(open, BoardLayout.Kind.DAILY, 0).y(), "above stays put");
        for (int i = 2; i < 5; i++) {
            assertEquals(cell(closed, BoardLayout.Kind.DAILY, i).y() + 40, cell(open, BoardLayout.Kind.DAILY, i).y());
        }
        assertEquals(cell(closed, BoardLayout.Kind.WEEKLY, 0).y() + 40, cell(open, BoardLayout.Kind.WEEKLY, 0).y());
        assertEquals(cell(closed, BoardLayout.Kind.BOUNTY, 0).y(), cell(open, BoardLayout.Kind.BOUNTY, 0).y(), "the other column is untouched");
        assertTrue(open.height() >= closed.height());
    }

    @Test
    void anOpenRightCardPushesTheCardsBelowItAndTheOverlapFreeLayoutHolds() {
        GuildData.Board b = board(5, true, true, true, true, true, true, true);
        BoardLayout.Layout closed = BoardLayout.of(b);
        BoardLayout.Layout open = BoardLayout.of(b, "grand", 30);
        assertEquals(cell(closed, BoardLayout.Kind.FEATURED, 0).y() + 30, cell(open, BoardLayout.Kind.FEATURED, 0).y());
        assertEquals(cell(closed, BoardLayout.Kind.TRIAL, 0).y() + 30, cell(open, BoardLayout.Kind.TRIAL, 0).y());
        assertEquals(cell(closed, BoardLayout.Kind.BOUNTY, 0).y(), cell(open, BoardLayout.Kind.BOUNTY, 0).y());
        for (BoardLayout.Cell a : open.cells()) {
            for (BoardLayout.Cell c : open.cells()) {
                if (a == c) continue;
                boolean apart = a.x() + a.w() <= c.x() || c.x() + c.w() <= a.x() || a.y() + a.h() <= c.y() || c.y() + c.h() <= a.y();
                assertTrue(apart, a.kind() + " overlaps " + c.kind());
            }
            assertTrue(a.y() + a.h() <= open.height() - BoardLayout.BOTTOM_PAD, a.kind() + " inside the height");
        }
    }

    @Test
    void anOpenCardTallerThanTheOtherColumnGrowsThePanel() {
        GuildData.Board b = board(1, false, true, false, false, false, false, false);
        assertTrue(BoardLayout.of(b, "daily0", 200).height() > BoardLayout.of(b).height() + 150);
    }

    @Test
    void anUnknownOrEmptyOpenIdChangesNothing() {
        GuildData.Board b = board(5, true, true, true, true, true, true, false);
        BoardLayout.Layout closed = BoardLayout.of(b);
        assertEquals(closed, BoardLayout.of(b, "", 50));
        assertEquals(closed, BoardLayout.of(b, "nope", 50));
    }

    @Test
    void anOpenCardsWholeBodyIsStillThatCardsHitArea() {
        GuildData.Board b = board(5, true, true, true, false, false, true, false);
        BoardLayout.Layout open = BoardLayout.of(b, "bounty", 44);
        BoardLayout.Cell c = cell(open, BoardLayout.Kind.BOUNTY, 0);
        assertEquals("bounty", open.idAt(c.x() + 10, c.y() + c.h() - 2));
        assertEquals("grand", open.idAt(c.x() + 10, c.y() + c.h() + BoardLayout.BIG_GAP + 2), "the next card starts right after");
    }

    @Test
    void onlyContractsEventsAndThePromotionOpenInPlace() {
        for (BoardLayout.Kind k : BoardLayout.Kind.values()) {
            boolean expect = switch (k) {
                case DAILY, WEEKLY, BOUNTY, GRAND, FEATURED, TRIAL -> true;
                default -> false;
            };
            assertEquals(expect, BoardLayout.expandable(k), k.toString());
        }
        assertEquals(BoardLayout.ROW_H, BoardLayout.baseHeight(BoardLayout.Kind.DAILY));
        assertEquals(BoardLayout.BIG_H, BoardLayout.baseHeight(BoardLayout.Kind.TRIAL));
    }

    // ---- hit-testing ----

    @Test
    void thePointAtEachCellsCentreResolvesToItsRowId() {
        BoardLayout.Layout layout = full();
        for (BoardLayout.Cell c : layout.cells()) {
            if (c.id().isEmpty()) continue;
            assertEquals(c.id(), layout.idAt(c.x() + c.w() / 2.0, c.y() + c.h() / 2.0), c.kind().toString());
        }
    }

    @Test
    void cellEdgesAreInclusiveOnTheTopLeftAndExclusiveOnTheBottomRight() {
        BoardLayout.Layout layout = full();
        BoardLayout.Cell c = cell(layout, BoardLayout.Kind.DAILY, 2);
        assertEquals("daily2", layout.idAt(c.x(), c.y()));
        assertEquals("daily2", layout.idAt(c.x() + c.w() - 0.01, c.y() + c.h() - 0.01));
        assertEquals("", layout.idAt(c.x() + c.w(), c.y() + c.h() / 2.0), "the column gap is dead space");
        assertEquals("", layout.idAt(c.x() + c.w() / 2.0, c.y() + c.h() + 0.5), "so is the gap between rows");
    }

    @Test
    void sectionLabelsAndTheOutsideAreNotClickable() {
        BoardLayout.Layout layout = full();
        BoardLayout.Cell section = cell(layout, BoardLayout.Kind.DAILY_SECTION, 0);
        assertEquals("", layout.idAt(section.x() + 2, section.y() + 2));
        assertEquals("", layout.idAt(-5, -5));
        assertEquals("", layout.idAt(BoardLayout.W + 5, 100));
        assertNull(layout.cellAt(BoardLayout.W / 2.0, layout.height() + 3));
    }

    @Test
    void theHeaderIsTheProfileRow() {
        BoardLayout.Layout layout = full();
        assertEquals("profile", layout.idAt(BoardLayout.PAD + 3, BoardLayout.HEADER_Y + 3));
    }

    /** The screen scales the panel to fit; a mouse position maps back to local coordinates through that scale. */
    @Test
    void aScaledMouseMapsToTheSameCellAsTheUnscaledOne() {
        BoardLayout.Layout layout = full();
        BoardLayout.Cell c = cell(layout, BoardLayout.Kind.BOUNTY, 0);
        float scale = 0.5f;
        int panelLeft = 100, panelTop = 40;
        double screenX = panelLeft + (c.x() + 10) * scale, screenY = panelTop + (c.y() + 10) * scale;
        assertEquals("bounty", layout.idAt((screenX - panelLeft) / scale, (screenY - panelTop) / scale));
    }

    // ---- helpers ----

    @Test
    void barFillIsEmptyAtZeroAtLeastOnePixelForAnyProgressAndFullAtTheGoal() {
        assertEquals(0, BoardLayout.fill(0, 10, 100));
        assertEquals(1, BoardLayout.fill(1, 1000, 100));
        assertEquals(50, BoardLayout.fill(5, 10, 100));
        assertEquals(100, BoardLayout.fill(10, 10, 100));
        assertEquals(100, BoardLayout.fill(99, 10, 100), "over the goal still fills the bar, never past it");
        assertEquals(0, BoardLayout.fill(5, 0, 100), "no goal, no bar (and no divide by zero)");
    }

    @Test
    void theYoursTickSitsInsideTheBarOrIsHidden() {
        assertEquals(-1, BoardLayout.markerX(0, 2000, 100));
        assertEquals(15, BoardLayout.markerX(300, 2000, 100));
        assertEquals(99, BoardLayout.markerX(5000, 2000, 100));
        assertEquals(-1, BoardLayout.markerX(10, 0, 100));
    }

    @Test
    void clipKeepsShortTextAndEllipsisesLongTextToTheWidth() {
        java.util.function.ToIntFunction<String> sixPerChar = s -> s.length() * 6;
        assertEquals("Mine 16 Gold Ore", BoardLayout.clip("Mine 16 Gold Ore", 100, sixPerChar));
        String clipped = BoardLayout.clip("Catch 16 things while fishing", 100, sixPerChar);
        assertTrue(clipped.endsWith("..."));
        assertTrue(sixPerChar.applyAsInt(clipped) <= 100);
        assertTrue(clipped.startsWith("Catch 16 thi"), "keeps as much as fits: " + clipped);
        assertEquals("", BoardLayout.clip("anything", 10, sixPerChar), "not even the dots fit");
        assertEquals("", BoardLayout.clip(null, 50, sixPerChar));
    }

    @Test
    void textHelpersFormatTheNumbersTheBoardShows() {
        GuildData.Board b = board(5, true, true, true, false, false, true, false);
        assertEquals("Reputation 612/1,000 to B", BoardLayout.rankLine(b));
        assertEquals("Today 40/2,000c, 2/15lv", BoardLayout.limitsLine(b));
        assertEquals("Rerolls left 1", BoardLayout.rerollLine(b));
        assertEquals("1,240", BoardLayout.number(1240));
        assertEquals("7/16", BoardLayout.progressText(entry("d", "progress", 7, 16)));
        GuildData.Entry visit = new GuildData.Entry("d", "daily", "t", null, "C", 0, 1, true, "progress", 0, 0, 0, false, "", "");
        assertEquals("not found yet", BoardLayout.progressText(visit));
        assertEquals("found", BoardLayout.progressText(new GuildData.Entry("d", "daily", "t", null, "C", 1, 1, true, "ready", 0, 0, 0, false, "", "")));
    }

    @Test
    void theTopRankHasNoNextRankLine() {
        GuildData.Board s = new GuildData.Board("S", 0xFFFFAA00, "Alice", "", 4000, 0, 200, 0, 0, 2000, 0, 15, 3, 0,
                false, "", List.of(), null, null, null, null, null, null);
        assertEquals("Reputation 4,000, the summit of the Guild", BoardLayout.rankLine(s));
    }

    @Test
    void theDailySummaryCountsDoneAndReady() {
        List<GuildData.Entry> list = List.of(entry("a", "done", 10, 10), entry("b", "ready", 10, 10),
                entry("c", "progress", 1, 10), entry("d", "done", 10, 10), entry("e", "progress", 0, 10));
        assertEquals("2/5 done, 1 ready", BoardLayout.dailySummary(list));
        assertEquals("0/1 done", BoardLayout.dailySummary(List.of(entry("a", "progress", 0, 1))));
    }
}
