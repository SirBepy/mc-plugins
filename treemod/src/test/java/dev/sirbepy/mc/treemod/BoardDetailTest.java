package dev.sirbepy.mc.treemod;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an opened card shows: the whole quest text first, the essentials after, never a wall of text. */
class BoardDetailTest {

    private static final ToIntFunction<String> SIX = s -> s.length() * 6;
    private static final int TEXT_W = 190;

    private static GuildData.Entry entry(String title, String state, int progress, int goal) {
        return new GuildData.Entry("daily0", "daily", title, "minecraft:stone", "C", progress, goal, false, state,
                35, 14, 1, false, "", "");
    }

    private static GuildData.Board board(int rerolls) {
        return new GuildData.Board("C", 0xFF55FFFF, "Alice", "B", 612, 1000, 31, 45, 40, 2000, 2, 15, rerolls, 2, false,
                "/warp guild", List.of(), null, null, null, null, null, null);
    }

    private static List<String> texts(BoardDetail.Detail d) {
        return d.lines().stream().map(BoardDetail.Line::text).toList();
    }

    @Test
    void theFullQuestTextComesFirstWrappedAndNeverClipped() {
        String title = "Deliver 16 Bread to the Guild kitchen and tell the cook the baker sent you";
        BoardDetail.Detail d = BoardDetail.contract(BoardLayout.Kind.DAILY, entry(title, "progress", 3, 16), board(1), TEXT_W, SIX);
        List<BoardDetail.Line> lines = d.lines();
        StringBuilder joined = new StringBuilder();
        int i = 0;
        while (i < lines.size() && lines.get(i).tone() == BoardDetail.Tone.TITLE) {
            assertTrue(SIX.applyAsInt(lines.get(i).text()) <= TEXT_W, "wrapped to the card: " + lines.get(i).text());
            joined.append(joined.isEmpty() ? "" : " ").append(lines.get(i).text());
            i++;
        }
        assertTrue(i >= 2, "a long title takes more than one line");
        assertEquals(title, joined.toString());
        assertFalse(joined.toString().contains("..."));
    }

    @Test
    void anInProgressContractShowsProgressRewardAndWhatToDoNextAndNothingElse() {
        BoardDetail.Detail d = BoardDetail.contract(BoardLayout.Kind.DAILY, entry("Mine 24 Coal Ore", "progress", 7, 24), board(2), TEXT_W, SIX);
        List<String> t = texts(d);
        assertEquals("Mine 24 Coal Ore", t.get(0));
        assertEquals("Progress: 7/24", t.get(1));
        assertEquals("Reward: 35 coins, +14 reputation, +1 level", t.get(2) + " " + t.get(3));
        assertTrue(t.get(2).startsWith("Reward:"), "the reward starts on its own line");
        assertTrue(String.join(" ", t).contains("/warp guild"), "says where to hand it in");
        assertTrue(String.join(" ", t).contains("2 rerolls left"));
        assertEquals("", d.action(), "nothing to claim yet");
        assertTrue(t.size() <= 8, "no wall of text: " + t);
    }

    @Test
    void aReadyContractOffersTheClaimButtonAndADoneOneOffersNothing() {
        BoardDetail.Detail ready = BoardDetail.contract(BoardLayout.Kind.DAILY, entry("Mine 24 Coal Ore", "ready", 24, 24), board(0), TEXT_W, SIX);
        assertEquals("Claim reward", ready.action());
        assertFalse(String.join(" ", texts(ready)).contains("/warp guild"), "the button replaces the hand-in hint");
        assertFalse(texts(ready).stream().anyMatch(s -> s.startsWith("Done")), "no 'Done.' line repeating the button");
        BoardDetail.Detail done = BoardDetail.contract(BoardLayout.Kind.DAILY, entry("Mine 24 Coal Ore", "done", 24, 24), board(0), TEXT_W, SIX);
        assertEquals("", done.action());
        assertTrue(String.join(" ", texts(done)).contains("Completed. The Guild thanks you."));
        assertFalse(texts(done).stream().anyMatch(s -> s.startsWith("Reward")), "a finished contract hides its reward");
    }

    @Test
    void noRerollHintWhenNoneAreLeftOrForTheWeekly() {
        BoardDetail.Detail none = BoardDetail.contract(BoardLayout.Kind.DAILY, entry("Mine 24 Coal Ore", "progress", 1, 24), board(0), TEXT_W, SIX);
        assertFalse(String.join(" ", texts(none)).contains("reroll"));
        BoardDetail.Detail weekly = BoardDetail.contract(BoardLayout.Kind.WEEKLY, entry("Slay a boss", "progress", 0, 1), board(3), TEXT_W, SIX);
        assertFalse(String.join(" ", texts(weekly)).contains("reroll"));
    }

    @Test
    void aVisitContractReadsFoundOrNotFound() {
        GuildData.Entry visit = new GuildData.Entry("daily1", "daily", "Find a woodland mansion", null, "B", 0, 1, true,
                "progress", 0, 0, 0, false, "", "");
        assertTrue(texts(BoardDetail.contract(BoardLayout.Kind.DAILY, visit, board(0), TEXT_W, SIX)).contains("Status: not found yet"));
    }

    @Test
    void aBountyTellsWhenItEndsWhoWonItOrWhoMayTakeIt() {
        GuildData.Entry live = new GuildData.Entry("bounty", "", "Slay 6 Wardens", null, "A", 2, 6, false, "progress", 500, 30, 2, false, "3h 10m", "");
        List<String> t = texts(BoardDetail.contract(BoardLayout.Kind.BOUNTY, live, board(0), TEXT_W, SIX));
        assertTrue(String.join(" ", t).contains("Ends in 3h 10m."));
        GuildData.Entry won = new GuildData.Entry("bounty", "", "Slay 6 Wardens", null, "A", 6, 6, false, "done", 500, 30, 2, false, "", "Bob");
        assertTrue(texts(BoardDetail.contract(BoardLayout.Kind.BOUNTY, won, board(0), TEXT_W, SIX)).contains("Claimed by Bob."));
        GuildData.Entry locked = new GuildData.Entry("bounty", "", "Slay 6 Wardens", null, "A", 0, 6, false, "locked", 500, 30, 2, false, "", "");
        assertTrue(texts(BoardDetail.contract(BoardLayout.Kind.BOUNTY, locked, board(0), TEXT_W, SIX)).contains("Open to A-Rank and up."));
    }

    @Test
    void theGrandQuestShowsTheTeamTotalYourShareAndTheClaim() {
        GuildData.Grand q = new GuildData.Grand("grand", "The Great Harvest", "minecraft:hay_block", 2000, 2000, 310, 40, "ready", 150, 30, 3);
        BoardDetail.Detail d = BoardDetail.grand(q, TEXT_W, SIX);
        assertEquals("The Great Harvest", texts(d).get(0));
        assertTrue(texts(d).contains("Together: 2,000 / 2,000"));
        assertTrue(texts(d).contains("Yours: 310 (40 earns a share)"));
        assertEquals("Claim share", d.action());
        BoardDetail.Detail open = BoardDetail.grand(new GuildData.Grand("grand", "The Great Harvest", null, 1240, 2000, 10, 40, "progress", 150, 30, 3), TEXT_W, SIX);
        assertEquals("", open.action());
    }

    @Test
    void aTrialShowsItsPartsFromTheRowLinesAndOnlyTheEssentialLines() {
        List<String> rowLines = List.of("Promotion Trial for B-Rank", "", "!- Defeat 10 Skeletons: 10 / 10", "- Mine 20 Gold Ore: 3 / 20",
                "", "Dying wipes this trial's progress.", "Time left: 2d 4h", "Reward: 500 coins, +60 reputation, and the rank", "",
                "Finish every part, then click here");
        GuildData.Trial t = new GuildData.Trial("trial", "Trial of the Deep", "active", 13, 30, "2d 4h");
        BoardDetail.Detail d = BoardDetail.trial(t, board(0), rowLines, TEXT_W, SIX);
        List<String> texts = texts(d);
        assertEquals("Do all of these in time:", texts.get(0));
        assertTrue(texts.contains("- Defeat 10 Skeletons: 10 / 10"));
        assertTrue(texts.contains("- Mine 20 Gold Ore: 3 / 20"));
        assertTrue(texts.contains("Time left: 2d 4h"));
        assertFalse(texts.contains("Promotion Trial for B-Rank"), "the header line is not repeated");
        assertEquals("", d.action());
        BoardDetail.Detail ready = BoardDetail.trial(new GuildData.Trial("trial", "Trial of the Deep", "ready", 30, 30, "2d"), board(0), rowLines, TEXT_W, SIX);
        assertEquals("Complete trial", ready.action());
    }

    @Test
    void anAvailableTrialListsWhatItAsksAndOffersToBegin() {
        List<String> rowLines = List.of("You have earned the right to attempt it.", "", "- Defeat the Warden", "- Without dying: a death wipes its progress",
                "", "You get 7 days once you begin.", "", "!Click to begin");
        BoardDetail.Detail d = BoardDetail.trial(new GuildData.Trial("trial", "Promotion Trial: Warden Hunt", "available", 0, 0, ""),
                board(0), rowLines, TEXT_W, SIX);
        assertTrue(texts(d).contains("- Defeat the Warden"));
        assertTrue(texts(d).contains("You get 7 days once you begin."));
        assertEquals("Begin trial", d.action());
    }

    @Test
    void aLockedTrialSaysHowFarOffItIs() {
        BoardDetail.Detail d = BoardDetail.trial(new GuildData.Trial("trial", "Next: B-Rank Adventurer", "locked", 0, 0, ""),
                board(0), List.of(), 300, SIX);
        assertEquals("Needed for the B-Rank trial:", texts(d).get(0));
        assertTrue(texts(d).contains("Reputation: 612 / 1,000 (388 to go)"));
        assertTrue(texts(d).contains("Contracts: 31 / 45 (14 to go)"));
        assertEquals("", d.action());
    }

    @Test
    void aLockedTrialMarksAMetRequirementDone() {
        GuildData.Board b = new GuildData.Board("C", 0xFF55FFFF, "Alice", "B", 1200, 1000, 31, 45, 0, 2000, 0, 15, 0, 0, false,
                "/warp guild", List.of(), null, null, null, null, null, null);
        BoardDetail.Detail d = BoardDetail.trial(new GuildData.Trial("trial", "Next: B-Rank", "locked", 0, 0, ""), b, List.of(), 300, SIX);
        assertTrue(texts(d).contains("Reputation: 1,200 / 1,000 (done)"));
        assertTrue(texts(d).contains("Contracts: 31 / 45 (14 to go)"));
    }

    @Test
    void anOpenTrialWithoutRowLinesStillListsTheBoardsObjectivesAndAnOldServerFallsBackToTheTitle() {
        GuildData.Trial t = new GuildData.Trial("trial", "Promotion Trial: Warden Hunt", "available", 0, 0, "",
                List.of("Defeat the Warden", "Without dying: a death wipes its progress"));
        List<String> t1 = texts(BoardDetail.trial(t, board(0), List.of(), TEXT_W, SIX));
        assertTrue(t1.contains("- Defeat the Warden"), t1.toString());
        GuildData.Trial old = new GuildData.Trial("trial", "Promotion Trial: Warden Hunt", "available", 0, 0, "");
        assertEquals("Promotion Trial: Warden Hunt", texts(BoardDetail.trial(old, board(0), List.of(), TEXT_W, SIX)).get(0));
    }

    // ---- the plain task leads every card ----

    private static GuildData.Entry withTask(String title, String kind, String state, String... tasks) {
        return new GuildData.Entry("daily1", kind, title, "minecraft:stone", "C", 0, 2, false, state, 140, 44, 2, true, "3h 10m", "",
                List.of(tasks));
    }

    @Test
    void aRareRequestLeadsWithItsRealTaskNotItsFlavourTitle() {
        BoardDetail.Detail d = BoardDetail.contract(BoardLayout.Kind.DAILY,
                withTask("A rare request: the swamp choir needs singers", "rare", "progress", "Breed Frogs twice"), board(2), 150, SIX);
        List<String> t = texts(d);
        assertEquals("Task: Breed Frogs twice", t.get(0));
        assertEquals(BoardDetail.Tone.TASK, d.lines().get(0).tone());
        assertEquals("Progress: 0/2", t.get(1));
        assertTrue(t.get(2).startsWith("Reward:"));
        assertFalse(String.join(" ", t).contains("swamp choir"), "the flavour stays on the card header only");
        assertTrue(String.join(" ", t).contains("/warp guild"), "the hand-in hint still closes the card");
    }

    @Test
    void everyCardKindLeadsWithTheTaskAndNothingOverflows() {
        String longTask = "Deliver 64 logs of any wood to the Guild kitchen and tell the cook the baker sent you";
        for (int textW : new int[]{60, 100, 160, 190, 260}) {
            List<BoardDetail.Detail> all = List.of(
                    BoardDetail.contract(BoardLayout.Kind.DAILY, withTask("Daily flavour", "daily", "progress", longTask), board(3), textW, SIX),
                    BoardDetail.contract(BoardLayout.Kind.DAILY, withTask("Rare flavour", "rare", "ready", "Breed Frogs twice"), board(3), textW, SIX),
                    BoardDetail.contract(BoardLayout.Kind.WEEKLY, withTask("Weekly flavour", "weekly", "progress", "Defeat 5 Wardens", "Mine 50 Ancient Debris"), board(3), textW, SIX),
                    BoardDetail.contract(BoardLayout.Kind.BOUNTY, withTask("Wanted: the phantom flock", "", "progress", "Defeat 6 Phantoms"), board(0), textW, SIX),
                    BoardDetail.contract(BoardLayout.Kind.FEATURED, withTask("Mine 20 Iron Ore", "", "locked", "Mine 20 Iron Ore"), board(0), textW, SIX),
                    BoardDetail.grand(new GuildData.Grand("grand", "The Great Harvest: harvest ripe crops", null, 1181, 2000, 81, 40, "progress", 150, 30, 3,
                            List.of("Harvest 2,000 ripe crops")), textW, SIX),
                    BoardDetail.trial(new GuildData.Trial("trial", "Trial", "active", 3, 30, "2d", List.of("Defeat the Warden")), board(0),
                            List.of("- Defeat the Warden: 0 / 1", "Time left: 2d", "Reward: 500 coins, +60 reputation, and the rank"), textW, SIX));
            for (BoardDetail.Detail d : all) {
                BoardDetail.Tone first = d.lines().get(0).tone();
                assertTrue(first == BoardDetail.Tone.TASK, "leads with the task: " + d.lines().get(0));
                for (BoardDetail.Line l : d.lines()) assertTrue(SIX.applyAsInt(l.text()) <= textW, textW + " wide: " + l.text());
            }
        }
    }

    @Test
    void aMultiPartContractListsEveryPartAndAnOldServerWithoutObjectivesKeepsTheTitle() {
        List<String> t = texts(BoardDetail.contract(BoardLayout.Kind.WEEKLY,
                withTask("Weekly flavour", "weekly", "progress", "Defeat 5 Wardens", "Mine 50 Ancient Debris"), board(0), TEXT_W, SIX));
        assertEquals(List.of("Do all of these:", "- Defeat 5 Wardens", "- Mine 50 Ancient Debris"), t.subList(0, 3));
        List<String> old = texts(BoardDetail.contract(BoardLayout.Kind.DAILY, entry("Mine 24 Coal Ore", "progress", 1, 24), board(0), TEXT_W, SIX));
        assertEquals("Mine 24 Coal Ore", old.get(0));
        assertFalse(old.stream().anyMatch(s -> s.startsWith("Task:")));
    }

    @Test
    void aMultiPartContractShowsEachPartsOwnCountInsteadOfOneCombinedNumber() {
        List<String> rowLines = List.of("Weekly contract, B-Rank", "", "- Enter the Trial Chambers: 0 / 1", "!- Defeat 8 Breezes: 8 / 8",
                "", "Reward: 300 coins, +160 reputation, +5 levels", "");
        GuildData.Entry e = new GuildData.Entry("weekly", "weekly", "Trial Run", "minecraft:trial_key", "B", 8, 9, false, "progress",
                300, 160, 5, false, "", "", List.of("Enter the Trial Chambers", "Defeat 8 Breezes"));
        BoardDetail.Detail d = BoardDetail.contract(BoardLayout.Kind.WEEKLY, e, board(0), rowLines, 260, SIX);
        List<String> t = texts(d);
        assertEquals(List.of("Do all of these:", "- Enter the Trial Chambers: 0 / 1", "- Defeat 8 Breezes: 8 / 8", "Parts done: 1 of 2"),
                t.subList(0, 4));
        assertEquals(BoardDetail.Tone.BODY, d.lines().get(1).tone(), "still to do");
        assertEquals(BoardDetail.Tone.GOOD, d.lines().get(2).tone(), "met");
        assertFalse(String.join(" ", t).contains("8/9"), "the combined count is gone: " + t);
        assertTrue(t.stream().anyMatch(s -> s.startsWith("Reward:")));
        for (int textW : new int[]{60, 100, 190}) {
            for (BoardDetail.Line l : BoardDetail.contract(BoardLayout.Kind.WEEKLY, e, board(0), rowLines, textW, SIX).lines()) {
                assertTrue(SIX.applyAsInt(l.text()) <= textW, textW + " wide: " + l.text());
            }
        }
    }

    @Test
    void aClaimedMultiPartContractNeverShowsItsHandedInItemsAsMissing() {
        List<String> rowLines = List.of("Weekly contract", "", "- Deliver 32 Bread: 0 / 32", "- Deliver 64 Torches: 0 / 64");
        GuildData.Entry e = new GuildData.Entry("weekly", "weekly", "Supply Run", "minecraft:paper", "E", 96, 96, false, "done",
                300, 160, 5, false, "", "", List.of("Deliver 32 Bread", "Deliver 64 Torches"));
        List<String> t = texts(BoardDetail.contract(BoardLayout.Kind.WEEKLY, e, board(0), rowLines, 260, SIX));
        assertEquals(List.of("Do all of these:", "- Deliver 32 Bread", "- Deliver 64 Torches", "Completed. The Guild thanks you."), t);
    }

    @Test
    void theExpandedHeightCountsEveryLineAndTheButton() {
        BoardDetail.Detail plain = new BoardDetail.Detail(List.of(new BoardDetail.Line("a", BoardDetail.Tone.BODY),
                new BoardDetail.Line("b", BoardDetail.Tone.BODY)), "");
        BoardDetail.Detail withButton = new BoardDetail.Detail(plain.lines(), "Claim");
        assertEquals(BoardDetail.PAD_TOP + 2 * BoardDetail.LINE_H + BoardDetail.PAD_BOTTOM, plain.height());
        assertEquals(plain.height() + BoardDetail.ACTION_GAP + BoardDetail.ACTION_H, withButton.height());
    }

    @Test
    void theActionButtonSitsInsideTheBottomOfTheOpenCardBelowTheLastLine() {
        GuildData.Board b = board(0);
        GuildData.Entry e = entry("Mine 24 Coal Ore", "ready", 24, 24);
        BoardDetail.Detail d = BoardDetail.contract(BoardLayout.Kind.BOUNTY, e, b, TEXT_W, SIX);
        BoardLayout.Cell closed = new BoardLayout.Cell(BoardLayout.Kind.BOUNTY, 0, "bounty", 100, 50, 168, BoardLayout.BIG_H);
        BoardLayout.Cell open = new BoardLayout.Cell(BoardLayout.Kind.BOUNTY, 0, "bounty", 100, 50, 168, BoardLayout.BIG_H + d.height());
        BoardDetail.Rect r = BoardDetail.actionRect(open);
        assertTrue(r.x() >= open.x() && r.x() + r.w() <= open.x() + open.w());
        assertTrue(r.y() + r.h() <= open.y() + open.h());
        int bodyTextEnd = closed.y() + closed.h() + BoardDetail.PAD_TOP + d.lines().size() * BoardDetail.LINE_H;
        assertTrue(r.y() >= bodyTextEnd, "the button does not cover the text");
        assertTrue(r.contains(r.x() + 1, r.y() + 1));
        assertFalse(r.contains(r.x() + r.w(), r.y()));
    }

    @Test
    void noLineOfAnyCardTypeIsWiderThanTheCardAtAnyWidth() {
        String longName = "Bartholomew-the-Extraordinarily-Long-Named-Player";
        GuildData.Entry big = new GuildData.Entry("daily0", "daily", "Defeat 3 Piglins of the castle guard (knights, archers, scouts...)",
                "minecraft:stone", "C", 3, 3, false, "ready", 98, 31, 2, true, "3h 10m", longName);
        GuildData.Entry bounty = new GuildData.Entry("bounty", "", "Slay 6 Wardens", null, "A", 2, 6, false, "progress", 500, 30, 2, true, "3h 10m", longName);
        GuildData.Entry wonBounty = new GuildData.Entry("bounty", "", "Slay 6 Wardens", null, "A", 6, 6, false, "done", 500, 30, 2, false, "", longName);
        GuildData.Grand grand = new GuildData.Grand("grand", "The Great Harvest of the Seven Valleys", null, 1181, 2000, 81, 40, "progress", 150, 30, 3);
        GuildData.Trial trial = new GuildData.Trial("trial", "Promotion Trial: the Warden Hunt of Ages", "active", 13, 30, "2d 4h");
        List<String> rowLines = List.of("!- Defeat 10 Skeletons at the very bottom of the world: 10 / 10", "- Mine 20 Gold Ore: 3 / 20",
                "Dying wipes this trial's progress, so be careful out there.", "Time left: 2d 4h", "Reward: 500 coins, +60 reputation, and the rank");
        for (int textW : new int[]{60, 100, 160, 190, 260}) {
            List<BoardDetail.Detail> all = List.of(
                    BoardDetail.contract(BoardLayout.Kind.DAILY, big, board(3), textW, SIX),
                    BoardDetail.contract(BoardLayout.Kind.BOUNTY, bounty, board(0), textW, SIX),
                    BoardDetail.contract(BoardLayout.Kind.BOUNTY, wonBounty, board(0), textW, SIX),
                    BoardDetail.grand(grand, textW, SIX),
                    BoardDetail.trial(trial, board(0), rowLines, textW, SIX),
                    BoardDetail.trial(new GuildData.Trial("trial", "Next: B-Rank Adventurer", "locked", 0, 0, ""), board(0), List.of(), textW, SIX));
            for (BoardDetail.Detail d : all)
                for (BoardDetail.Line l : d.lines())
                    assertTrue(SIX.applyAsInt(l.text()) <= textW, textW + " wide: " + l.text());
        }
    }

    @Test
    void theRewardLineWrapsInsteadOfRunningPastTheCard() {
        // The shipped 1.0.7 bug: a 41-character reward line was added unwrapped and ran past the card.
        BoardDetail.Detail d = BoardDetail.contract(BoardLayout.Kind.DAILY,
                new GuildData.Entry("daily0", "daily", "Hunt", null, "C", 1, 3, false, "progress", 98, 31, 2, false, "", ""), board(0), 150, SIX);
        List<String> t = texts(d);
        assertEquals(List.of("Reward: 98 coins,", "+31 reputation, +2 levels"), t.subList(2, 4), "broken between reward parts, never inside one");
        assertTrue(t.stream().allMatch(s -> SIX.applyAsInt(s) <= 150));
    }

    // ---- wrap ----

    @Test
    void wrapBreaksAtSpacesAndKeepsEveryWord() {
        List<String> lines = BoardDetail.wrap("aaa bbb ccc ddd", 7 * 6, SIX);
        assertEquals(List.of("aaa bbb", "ccc ddd"), lines);
    }

    @Test
    void wrapSplitsAWordWiderThanTheLineInsteadOfOverflowing() {
        List<String> lines = BoardDetail.wrap("supercalifragilistic", 8 * 6, SIX);
        assertTrue(lines.size() >= 3);
        for (String l : lines) assertTrue(SIX.applyAsInt(l) <= 8 * 6, l);
        assertEquals("supercalifragilistic", String.join("", lines));
    }

    @Test
    void wrapOfNothingIsNoLines() {
        assertTrue(BoardDetail.wrap("", 100, SIX).isEmpty());
        assertTrue(BoardDetail.wrap(null, 100, SIX).isEmpty());
        assertEquals(List.of("one line"), BoardDetail.wrap("one line", 100, SIX));
    }
}
