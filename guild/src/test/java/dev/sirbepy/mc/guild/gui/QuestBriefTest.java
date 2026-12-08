package dev.sirbepy.mc.guild.gui;

import dev.sirbepy.mc.guild.GuildTestBase;
import dev.sirbepy.mc.guild.contract.Trials;
import dev.sirbepy.mc.guild.data.ActiveContract;
import dev.sirbepy.mc.guild.data.Member;
import dev.sirbepy.mc.guild.rank.Rank;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The sidebar's text and toggle. The scoreboard write itself is not covered: MockBukkit lacks
 * {@code Score#customName}, which would mark a test SKIPPED.
 */
class QuestBriefTest extends GuildTestBase {

    private QuestBrief brief() {
        return new GuildMenus(guild).brief();
    }

    private static void clearBoard(Member member) {
        member.dailies().clear();
        member.setWeekly(null);
        member.setTrial(null);
    }

    @Test
    void everyPartOfAContractHasItsOwnCount() {
        Member member = join(alice);
        clearBoard(member);
        ActiveContract trial = ActiveContract.fresh(Trials.forRank(Rank.D), Rank.E);
        trial.setProgress(0, 7);
        member.setTrial(trial);
        give(alice, Material.IRON_SWORD, 1);

        assertEquals(List.of(
                new QuestBrief.Line("Proof of Steel", false),
                new QuestBrief.Line("Defeat 25 hostile mobs: 7 / 25", false),
                new QuestBrief.Line("Hand the examiner an Iron Sword: 1 / 1", true)), brief().lines(alice, member));
    }

    @Test
    void claimedContractsDropOffTheList() {
        Member member = join(alice);
        clearBoard(member);
        ActiveContract trial = ActiveContract.fresh(Trials.forRank(Rank.D), Rank.E);
        trial.markClaimed();
        member.setTrial(trial);

        assertEquals(List.of(new QuestBrief.Line("No open contracts", false)), brief().lines(alice, member));
    }

    @Test
    void titlesGiveWayBeforeAnyPartDoes() {
        Member member = join(alice);
        clearBoard(member);
        // Six two-part contracts make 18 lines with titles and 12 without.
        for (int i = 0; i < 6; i++) {
            member.dailies().add(ActiveContract.fresh(Trials.forRank(Rank.D), Rank.E));
        }

        List<QuestBrief.Line> lines = brief().lines(alice, member);
        assertEquals(12, lines.size());
        assertTrue(lines.stream().noneMatch(l -> l.text().equals("Proof of Steel")));
    }

    @Test
    void tooManyPartsSayHowManyAreLeftOut() {
        Member member = join(alice);
        clearBoard(member);
        for (int i = 0; i < 9; i++) {
            member.dailies().add(ActiveContract.fresh(Trials.forRank(Rank.D), Rank.E));
        }

        List<QuestBrief.Line> lines = brief().lines(alice, member);
        assertEquals(QuestBrief.MAX_LINES, lines.size());
        assertEquals("+4 more in /guild", lines.getLast().text());
    }

    @Test
    void toggleIsOffByDefaultAndSurvivesAReload() {
        Member member = join(alice);
        assertFalse(member.questBrief());

        brief().toggle(alice);

        assertTrue(member.questBrief());
        store.save();
        assertTrue(newStore().member(alice.getUniqueId()).questBrief());
    }

    @Test
    void aForeignSidebarIsNeverClobberedAndThePlayerIsTold() {
        join(alice);
        var foreign = Bukkit.getScoreboardManager().getNewScoreboard();
        foreign.registerNewObjective("haru-quest", Criteria.DUMMY, Component.text("Spirit Requests"))
                .setDisplaySlot(DisplaySlot.SIDEBAR);
        alice.setScoreboard(foreign);
        QuestBrief brief = brief();
        lastLine(alice);

        brief.toggle(alice);
        assertTrue(lastLine(alice).contains("another sidebar"));
        brief.tick(server.getOnlinePlayers());
        brief.toggle(alice);

        assertSame(foreign, alice.getScoreboard());
    }
}
