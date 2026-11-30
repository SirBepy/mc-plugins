package dev.sirbepy.mc.treemod;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Hall of Fame's placement, hit-testing, scrolling and text rules, free of Minecraft types. */
class HallLayoutTest {

    /** Six pixels a character: wide enough that long names overflow, so the no-overflow rules are exercised. */
    private static final java.util.function.ToIntFunction<String> WIDTH = s -> s.length() * 6;

    private static GuildData.Card first(String rank, boolean held) {
        return new GuildData.Card("first:" + rank, "first", "First " + rank + "-Rank Adventurer", "minecraft:name_tag",
                0xFF55FF55, held ? "held" : "unclaimed",
                held ? List.of(new GuildData.Holder("234a3756-c98e-4122-9289-a1dcceb2a0b8", "CoffiebagSupreme")) : List.of(),
                "", held ? "2026-10-08 12:00" : "", List.of());
    }

    private static GuildData.Card record(String id, boolean held) {
        return new GuildData.Card(id, "record", "Most " + id, "minecraft:writable_book", 0xFFC8913A, held ? "held" : "unclaimed",
                held ? List.of(new GuildData.Holder("234a3756-c98e-4122-9289-a1dcceb2a0b8", "CoffiebagSupreme")) : List.of(),
                held ? "212 contracts" : "", "", held ? List.of("1. CoffiebagSupreme: 212", "2. Alice: 40") : List.of());
    }

    private static GuildData.Card dragon(int party) {
        List<GuildData.Holder> holders = new ArrayList<>();
        for (int i = 0; i < party; i++) holders.add(new GuildData.Holder("234a3756-c98e-4122-9289-a1dcceb2a0b" + i, "Hero" + i));
        return new GuildData.Card("firstDragon", "dragon", "The First Dragon", "minecraft:dragon_head", 0xFFFF55FF,
                party > 0 ? "held" : "unclaimed", holders, "", party > 0 ? "2026-10-09 20:11" : "", List.of());
    }

    private static GuildData.Hall hall(int firsts, int records) {
        List<GuildData.Card> f = new ArrayList<>();
        for (int i = 0; i < firsts; i++) f.add(i == firsts - 1 ? dragon(3) : first("" + (char) ('D' + i), i % 2 == 0));
        List<GuildData.Card> r = new ArrayList<>();
        for (int i = 0; i < records; i++) r.add(record("r" + i, i % 2 == 0));
        return new GuildData.Hall(List.of(new GuildData.Section("firsts", "FIRSTS", "never change hands", f),
                new GuildData.Section("records", "RECORDS", "change hands", r)));
    }

    private static GuildData.Hall full() {
        return hall(7, 7);
    }

    @Test
    void everyCellSitsInsideThePanelAndNoTwoOverlap() {
        for (String open : new String[]{"", "first:D", "first:E", "firstDragon", "r0", "r6"}) {
            HallLayout.Layout layout = HallLayout.of(full(), 2, open, 52);
            for (HallLayout.Cell a : layout.cells()) {
                assertTrue(a.x() >= HallLayout.PAD && a.x() + a.w() <= HallLayout.W - HallLayout.PAD, a.id() + " inside the margins (open " + open + ")");
                assertTrue(a.y() >= HallLayout.bodyTop(2) && a.y() + a.h() <= layout.height() - HallLayout.BOTTOM_PAD, a.id() + " inside the height");
                for (HallLayout.Cell b : layout.cells()) {
                    if (a == b) continue;
                    boolean apart = a.x() + a.w() <= b.x() || b.x() + b.w() <= a.x() || a.y() + a.h() <= b.y() || b.y() + b.h() <= a.y();
                    assertTrue(apart, a.id() + " overlaps " + b.id() + " (open " + open + ")");
                }
            }
        }
    }

    @Test
    void sevenCardsMakeFourRowsOfTwoColumnsAndFourteenFitInOneHall() {
        HallLayout.Layout layout = HallLayout.of(full(), 2);
        List<HallLayout.Cell> cards = layout.cells().stream().filter(c -> c.kind() == HallLayout.Kind.CARD).toList();
        assertEquals(14, cards.size());
        long firstsRows = cards.stream().filter(c -> c.section() == 0).map(HallLayout.Cell::y).distinct().count();
        assertEquals(4, firstsRows);
        assertEquals(HallLayout.PAD, cards.getFirst().x());
        assertEquals(HallLayout.PAD + HallLayout.CARD_W + HallLayout.COL_GAP, cards.get(1).x());
        assertEquals(HallLayout.W - HallLayout.PAD, cards.get(1).x() + cards.get(1).w());
    }

    @Test
    void sectionsAreLabelledAndTheBackButtonSitsLast() {
        HallLayout.Layout layout = HallLayout.of(full(), 2);
        List<HallLayout.Cell> sections = layout.cells().stream().filter(c -> c.kind() == HallLayout.Kind.SECTION).toList();
        assertEquals(2, sections.size());
        assertTrue(sections.get(1).y() > sections.get(0).y());
        HallLayout.Cell back = layout.cells().getLast();
        assertEquals(HallLayout.Kind.BACK, back.kind());
        assertEquals("back", back.id());
        assertEquals(back.y() + HallLayout.BUTTON_H + HallLayout.BOTTOM_PAD, layout.height());
    }

    @Test
    void aSectionLabelTakesNoClicksButACardAndTheBackButtonDo() {
        HallLayout.Layout layout = HallLayout.of(full(), 2);
        HallLayout.Cell section = layout.cells().getFirst();
        assertNull(layout.cellAt(section.x() + 2, section.y() + 2));
        HallLayout.Cell card = layout.cells().get(1);
        assertEquals(card.id(), layout.cellAt(card.x() + 3, card.y() + 3).id());
        HallLayout.Cell back = layout.cells().getLast();
        assertEquals("back", layout.cellAt(back.x() + 1, back.y() + 1).id());
    }

    @Test
    void anOpenCardSpansTheWidthAndPushesEverythingBelowItDown() {
        HallLayout.Layout closed = HallLayout.of(full(), 2);
        HallLayout.Layout open = HallLayout.of(full(), 2, "first:E", 52);
        HallLayout.Cell cell = open.cells().stream().filter(c -> c.id().equals("first:E")).findFirst().orElseThrow();
        assertEquals(HallLayout.PAD, cell.x());
        assertEquals(HallLayout.W - 2 * HallLayout.PAD, cell.w());
        assertEquals(HallLayout.CARD_H + 52, cell.h());
        assertTrue(open.height() > closed.height());
        HallLayout.Cell closedBack = closed.cells().getLast(), openBack = open.cells().getLast();
        assertTrue(openBack.y() > closedBack.y());
    }

    @Test
    void anUnknownOpenIdChangesNothing() {
        assertEquals(HallLayout.of(full(), 2), HallLayout.of(full(), 2, "nope", 99));
    }

    @Test
    void theHeaderGrowsWithTheSubtitleLines() {
        assertTrue(HallLayout.of(full(), 3).height() > HallLayout.of(full(), 1).height());
    }

    @Test
    void anEmptyHallStillHasTheBackButton() {
        HallLayout.Layout layout = HallLayout.of(new GuildData.Hall(List.of()), 0);
        assertEquals(1, layout.cells().size());
        assertNotNull(layout.cellAt(HallLayout.PAD + 1, layout.cells().getFirst().y() + 1));
    }

    // ---- scale and scroll ----

    @Test
    void aHallThatFitsIsNotScrolledOrShrunk() {
        int content = 330;
        assertEquals(1f, HallLayout.scale(640, 360, content));
        assertEquals(content, HallLayout.viewHeight(360, 1f, content));
        assertEquals(0, HallLayout.clampScroll(50, content, content));
    }

    @Test
    void aShortWindowShrinksDownToTheSmallestReadableScaleThenScrolls() {
        int content = 400;
        float shrunk = HallLayout.scale(640, 300, content);
        assertTrue(shrunk < 1f && shrunk >= HallLayout.MIN_SCALE, "shrinks first: " + shrunk);

        float floor = HallLayout.scale(640, 200, content);
        assertEquals(HallLayout.MIN_SCALE, floor, "never below the floor while the width allows it");
        int view = HallLayout.viewHeight(200, floor, content);
        assertTrue(view < content, "the viewport is shorter than the hall, so it scrolls");
        assertTrue(view * floor <= 200 - HallLayout.MARGIN, "the viewport fits the window");
    }

    @Test
    void aNarrowWindowShrinksPastTheFloorBecauseTheWidthMustFit() {
        float s = HallLayout.scale(200, 1000, 300);
        assertEquals((200 - HallLayout.MARGIN) / (float) HallLayout.W, s, 0.0001f);
    }

    @Test
    void scrollNeverLeavesTheContent() {
        assertEquals(0, HallLayout.clampScroll(-40, 400, 150));
        assertEquals(250, HallLayout.clampScroll(999, 400, 150));
        assertEquals(120, HallLayout.clampScroll(120, 400, 150));
    }

    @Test
    void openingACardBelowTheFoldScrollsItIntoView() {
        HallLayout.Layout layout = HallLayout.of(full(), 2, "r6", 52);
        HallLayout.Cell cell = layout.cells().stream().filter(c -> c.id().equals("r6")).findFirst().orElseThrow();
        int view = 150;
        int inset = HallLayout.bodyViewTop(2);
        int scroll = HallLayout.scrollTo(cell, 0, view, layout.height(), inset);
        assertTrue(cell.y() - scroll >= inset && cell.y() + cell.h() <= scroll + view, "fully visible, under the header, at scroll " + scroll);
        assertEquals(scroll, HallLayout.scrollTo(cell, scroll, view, layout.height(), inset), "already in view: no movement");
    }

    // ---- text ----

    @Test
    void aHeldFirstSaysTheHolderAndTheDateAndARecordTheValue() {
        HallLayout.Summary first = HallLayout.summary(first("D", true));
        assertEquals("CoffiebagSupreme", first.holder());
        assertEquals("2026-10-08 12:00", first.detail());
        HallLayout.Summary record = HallLayout.summary(record("contracts", true));
        assertEquals("CoffiebagSupreme", record.holder());
        assertEquals("212 contracts", record.detail());
    }

    @Test
    void anUnclaimedCardIsDimAndAPartyCountsTheRest() {
        assertEquals("Unclaimed", HallLayout.summary(first("S", false)).holder());
        assertEquals("", HallLayout.summary(first("S", false)).detail());
        assertEquals("Hero0 +2", HallLayout.summary(dragon(3)).holder());
    }

    @Test
    void aFirstRankCardCarriesItsLetterAndOnlyHeldRecordsAndDragonsGetTheTrophy() {
        assertEquals("D", HallLayout.rankLetter(first("D", true)));
        assertEquals("", HallLayout.rankLetter(record("x", true)));
        assertTrue(HallLayout.trophy(record("x", true)));
        assertTrue(HallLayout.trophy(dragon(2)));
        assertTrue(!HallLayout.trophy(record("x", false)));
        assertTrue(!HallLayout.trophy(first("D", true)));
    }

    @Test
    void anOpenCardNeverHasALineWiderThanItsTextAtAnyWidth() {
        List<GuildData.Card> cards = List.of(first("D", true), first("S", false), record("a-very-long-record-name-indeed", true),
                dragon(6), record("x", false));
        for (int textW = 60; textW <= 330; textW += 15) {
            for (GuildData.Card c : cards) {
                for (BoardDetail.Line line : HallLayout.detail(c, textW, WIDTH).lines()) {
                    assertTrue(WIDTH.applyAsInt(line.text()) <= textW, "'" + line.text() + "' wider than " + textW);
                }
            }
        }
    }

    @Test
    void aRecordsDetailListsTheTopPlacesAndADragonsListsEveryPartyMember() {
        List<String> record = HallLayout.detail(record("x", true), 300, WIDTH).lines().stream().map(BoardDetail.Line::text).toList();
        assertTrue(record.contains("1. CoffiebagSupreme: 212") && record.contains("2. Alice: 40"), record.toString());
        List<String> dragon = HallLayout.detail(dragon(3), 300, WIDTH).lines().stream().map(BoardDetail.Line::text).toList();
        assertTrue(dragon.containsAll(List.of("- Hero0", "- Hero1", "- Hero2")), dragon.toString());
    }

    @Test
    void aClosedCardsClippedTextStaysInsideItsCardAndTheFullNameIsInTheDetail() {
        GuildData.Card c = record("a-very-long-record-name-that-cannot-fit-in-a-card", true);
        int textW = HallLayout.textWidth(HallLayout.CARD_W);
        String clipped = BoardLayout.clip(HallLayout.summary(c).title(), textW, WIDTH);
        assertTrue(WIDTH.applyAsInt(clipped) <= textW);
        assertTrue(clipped.endsWith("..."));
        String full = String.join(" ", HallLayout.detail(c, 300, WIDTH).lines().stream().map(BoardDetail.Line::text).toList());
        assertTrue(full.contains("Most a-very-long-record-name-that-cannot-fit-in-a-card".substring(0, 20)), full);
    }

    @Test
    void aSlainDragonWithNoPartyStillSaysWhoNotInsteadOfABlankLine() {
        GuildData.Card dragon = new GuildData.Card("firstDragon", "dragon", "The First Dragon", "minecraft:dragon_head",
                0xFFFF55FF, "held", List.of(), "", "2026-10-09 20:11", List.of());
        assertEquals("No Guild adventurer", HallLayout.summary(dragon).holder());
    }

    @Test
    void aHallThatExactlyFitsTheWindowDoesNotScrollByAPixel() {
        for (int content = 200; content < 600; content += 7) {
            for (int win = 180; win < 700; win += 13) {
                float s = HallLayout.scale(2000, win, content);
                if (s * content <= win - HallLayout.MARGIN) {
                    assertEquals(content, HallLayout.viewHeight(win, s, content), "content " + content + " window " + win);
                }
            }
        }
        int content = 356, win = content + HallLayout.MARGIN;
        assertEquals(content, HallLayout.viewHeight(win, HallLayout.scale(2000, win, content), content));
    }

    @Test
    void anEarlierDragonSaysItFellBeforeTheRecords() {
        GuildData.Card earlier = new GuildData.Card("firstDragon", "dragon", "The First Dragon", "minecraft:dragon_head",
                0xFFFF55FF, "earlier", List.of(), "", "", List.of());
        assertEquals("Fell before the Guild", HallLayout.summary(earlier).holder());
        assertTrue(HallLayout.detail(earlier, 300, WIDTH).lines().stream().anyMatch(l -> l.text().contains("before the Guild kept records")));
    }
}
