package dev.sirbepy.mc.guild.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sirbepy.mc.guild.GuildTestBase;
import dev.sirbepy.mc.guild.data.ActiveContract;
import dev.sirbepy.mc.guild.data.Commission;
import dev.sirbepy.mc.guild.contract.Objective;
import dev.sirbepy.mc.guild.data.LedgerEntry;
import dev.sirbepy.mc.guild.data.Member;
import dev.sirbepy.mc.guild.rank.Rank;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@code guild:ui} plugin channel, with a fake "client" that records every snapshot sent. */
class GuildChannelTest extends GuildTestBase {

    private GuildMenus menus;
    private GuildChannel channel;
    /** Players whose client registered guild:ui. */
    private final Set<UUID> modded = new HashSet<>();
    private final List<JsonObject> sent = new ArrayList<>();

    @BeforeEach
    void setUpChannel() {
        menus = new GuildMenus(guild);
        channel = new GuildChannel(guild, menus, p -> modded.contains(p.getUniqueId()),
                (p, bytes) -> sent.add(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()));
        menus.setChannel(channel);
    }

    @AfterEach
    void tearDownChannel() {
        // GuildTestBase#tearDownGuild (MockBukkit.unmock) runs after this via its own @AfterEach.
    }

    private void modded(Player player) {
        modded.add(player.getUniqueId());
    }

    private JsonObject last() {
        assertFalse(sent.isEmpty(), "nothing was sent to the mod");
        return sent.get(sent.size() - 1);
    }

    private void request(Player p, String json) {
        channel.onPluginMessageReceived(GuildChannel.CHANNEL, p, json.getBytes(StandardCharsets.UTF_8));
    }

    private static JsonObject row(JsonObject snapshot, String id) {
        for (JsonElement e : snapshot.getAsJsonArray("rows")) {
            JsonObject r = e.getAsJsonObject();
            if (r.get("id").getAsString().equals(id)) return r;
        }
        throw new AssertionError("no row " + id + " in " + snapshot);
    }

    private static boolean hasRow(JsonObject snapshot, String id) {
        for (JsonElement e : snapshot.getAsJsonArray("rows")) {
            if (e.getAsJsonObject().get("id").getAsString().equals(id)) return true;
        }
        return false;
    }

    private void click(Player p, String screen, String row) {
        click(p, screen, row, "left");
    }

    private void click(Player p, String screen, String row, String button) {
        JsonObject o = new JsonObject();
        o.addProperty("op", "click");
        o.addProperty("screen", screen);
        o.addProperty("row", row);
        o.addProperty("button", button);
        channel.onPluginMessageReceived(GuildChannel.CHANNEL, p, o.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void withTheModOpenSendsTheBoardInsteadOfTheChest() {
        join(alice);
        modded(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        JsonObject board = last();
        assertEquals("guild", board.get("type").getAsString());
        assertEquals("main", board.get("screen").getAsString());
        assertTrue(hasRow(board, "profile"));
        assertEquals(InventoryType.CRAFTING, alice.getOpenInventory().getType(), "no chest menu opened");
    }

    @Test
    void withoutTheModTheChestOpensAndNothingIsSent() {
        join(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertTrue(sent.isEmpty());
        assertEquals(InventoryType.CHEST, alice.getOpenInventory().getType(), "the chest menu opened");
    }

    @Test
    void aStrangerGetsTheRegistrationScreenAndCanJoinFromIt() {
        modded(alice);
        bank.set(alice, 600);
        menus.desk().visit(alice, alice.getLocation());
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertEquals("registration", last().get("screen").getAsString());

        click(alice, "registration", "register");

        assertNotNull(guild.member(alice));
        assertEquals(100, bank.balance(alice));
        assertEquals("main", last().get("screen").getAsString());
    }

    @Test
    void awayFromTheHallAStrangerCannotRegister() {
        modded(alice);
        bank.set(alice, 600);
        click(alice, "registration", "register");
        assertNull(store.member(alice.getUniqueId()));
        assertTrue(lastLine(alice).contains("Guild Hall"));
    }

    @Test
    void atTheDeskADailyClaimPaysAndARerollDraws() {
        Member member = join(alice);
        modded(alice);
        ActiveContract daily = placeDaily(member, "e_zombies");
        guild.progress(alice, Objective.Kind.HUNT, Set.of("ZOMBIE"), 12);
        menus.desk().visit(alice, alice.getLocation());

        click(alice, "main", "daily1");
        assertTrue(daily.claimed());
        assertTrue(bank.balance(alice) > 0);

        click(alice, "main", "daily0", "right");
        assertEquals(1, member.rerollsUsed());
    }

    @Test
    void awayFromTheHallClaimsAndRerollsDoNothing() {
        Member member = join(alice);
        modded(alice);
        ActiveContract daily = placeDaily(member, "e_zombies");
        guild.progress(alice, Objective.Kind.HUNT, Set.of("ZOMBIE"), 12);

        click(alice, "main", "daily1");

        assertFalse(daily.claimed());
        assertEquals(0, bank.balance(alice));
        assertTrue(lastLine(alice).contains("Guild Hall"));
    }

    @Test
    void infoNavigatesToTheHallOfFameAndBackReturnsToTheBoard() {
        join(alice);
        modded(alice);
        click(alice, "main", "info");
        assertEquals("hallOfFame", last().get("screen").getAsString());
        assertTrue(hasRow(last(), "firstDragon"));

        click(alice, "hallOfFame", "back");
        assertEquals("main", last().get("screen").getAsString());
    }

    @Test
    void profileNavigatesToTitlesAndWearingATitleUpdatesTheMember() {
        Member member = join(alice);
        modded(alice);
        guild.achievements().grant(alice, member, "founder");
        click(alice, "main", "profile");
        assertEquals("titles", last().get("screen").getAsString());
        assertTrue(hasRow(last(), "title:founder"));

        click(alice, "titles", "title:founder");
        assertEquals("founder", member.activeTitle());

        click(alice, "titles", "showToggle");
        assertTrue(member.showTitle());
    }

    @Test
    void onlyTheGuildmasterReachesTheOfficeAndCanWithdraw() {
        join(alice);
        Member gmMember = join(gm);
        modded(alice);
        modded(gm);

        click(alice, "main", "office");
        assertTrue(sent.isEmpty(), "a member clicking the office row (never shown to one) gets nothing");

        click(gm, "main", "office");
        assertEquals("office", last().get("screen").getAsString());

        click(gm, "office", "withdraw100");
        assertEquals(100, bank.balance(gm));
        assertEquals(900, store.treasury().balance());
        assertEquals(gmMember, guild.member(gm));
    }

    @Test
    void commissionsScreenLetsAnEligibleMemberClaimAndTheGuildmasterManage() {
        join(alice);
        join(gm);
        store.treasury().record(clock.nowMillis(), LedgerEntry.Kind.ADJUST, 1000, "test");
        guild.office().postCommission(gm, new Objective(Objective.Kind.HUNT, Set.of("ZOMBIE"), 1, "Hunt 1 Zombie"), 50, Rank.E);
        Commission commission = store.commissions().getFirst();
        guild.progress(alice, Objective.Kind.HUNT, Set.of("ZOMBIE"), 1);
        modded(alice);
        modded(gm);

        click(alice, "commissions", "commission:" + commission.id());
        assertEquals(Commission.Status.OPEN, commission.status(), "not at the desk yet");

        menus.desk().visit(alice, alice.getLocation());
        click(alice, "commissions", "commission:" + commission.id());
        assertEquals(Commission.Status.CLAIMED, commission.status());
    }

    @Test
    void malformedOrUnknownRequestsAreIgnored() {
        join(alice);
        modded(alice);
        request(alice, "not json");
        request(alice, "[1,2]");
        request(alice, "{\"op\":\"click\"}");
        request(alice, "{\"op\":\"click\",\"screen\":\"nowhere\",\"row\":\"x\"}");
        request(alice, "{\"op\":\"teleport\"}");
        channel.onPluginMessageReceived("other:channel", alice, "{\"op\":\"hello\"}".getBytes(StandardCharsets.UTF_8));
        assertTrue(sent.isEmpty());
    }

    @Test
    void helloIsRecordedWithoutError() {
        request(alice, "{\"op\":\"hello\",\"v\":1}");
        assertTrue(sent.isEmpty(), "hello never answers with a snapshot");
    }

    // ---- the wide board: a structured "board" object for clients that said hello with v2 ----

    private void helloBoard(Player p) {
        modded(p);
        request(p, "{\"op\":\"hello\",\"v\":2}");
    }

    private JsonObject board() {
        JsonObject board = last().getAsJsonObject("board");
        assertNotNull(board, "the main screen carries a board for a v2 client: " + last());
        return board;
    }

    private static JsonObject entry(JsonObject board, String id) {
        for (JsonElement e : board.getAsJsonArray("dailies")) {
            if (e.getAsJsonObject().get("id").getAsString().equals(id)) return e.getAsJsonObject();
        }
        throw new AssertionError("no daily " + id);
    }

    @Test
    void aClientThatNeverSaidHelloOrSaidV1GetsNoBoard() {
        join(alice);
        modded(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertFalse(last().has("board"), "no hello at all: the flat rows only");

        request(alice, "{\"op\":\"hello\",\"v\":1}");
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertFalse(last().has("board"), "v1 predates the board");
        assertTrue(hasRow(last(), "daily0"), "the flat rows are still all there");
    }

    @Test
    void aV2ClientGetsTheBoardOnTheMainScreenOnly() {
        join(alice);
        helloBoard(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertTrue(last().has("board"));

        click(alice, "main", "commissions");
        assertEquals("commissions", last().get("screen").getAsString());
        assertFalse(last().has("board"), "only the main screen has a board");
    }

    @Test
    void everyBoardEntryPointsAtAFlatRowSoTooltipsAndClicksStillWork() {
        join(alice);
        helloBoard(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        JsonObject snapshot = last();
        JsonObject board = board();

        assertEquals(guild.member(alice).dailies().size(), board.getAsJsonArray("dailies").size());
        for (JsonElement e : board.getAsJsonArray("dailies")) {
            assertTrue(hasRow(snapshot, e.getAsJsonObject().get("id").getAsString()));
        }
        for (String key : List.of("weekly", "bounty", "grand", "trial")) {
            if (board.has(key)) assertTrue(hasRow(snapshot, board.getAsJsonObject(key).get("id").getAsString()), key);
        }
        assertTrue(hasRow(snapshot, "profile"));
        assertTrue(hasRow(snapshot, "commissions"));
        assertTrue(hasRow(snapshot, "info"));
    }

    @Test
    void aDailyReportsItsProgressGoalIconRewardAndState() {
        Member member = join(alice);
        helloBoard(alice);
        ActiveContract daily = placeDaily(member, "e_zombies");
        guild.progress(alice, Objective.Kind.HUNT, Set.of("ZOMBIE"), 4);
        menus.open(alice, GuildMenus.Screen.MAIN);

        JsonObject d = entry(board(), "daily1");
        assertEquals("daily", d.get("kind").getAsString());
        assertEquals(daily.def().title(), d.get("title").getAsString());
        assertEquals(4, d.get("progress").getAsInt());
        assertEquals(daily.def().objectives().getFirst().amount(), d.get("goal").getAsInt());
        assertEquals("progress", d.get("state").getAsString());
        assertEquals(daily.def().icon().getKey().toString(), d.get("icon").getAsString());
        assertEquals(daily.reward().coins(), d.get("coins").getAsInt());
        assertEquals(daily.reward().reputation(), d.get("repReward").getAsInt());
        assertFalse(d.get("visit").getAsBoolean());

        guild.progress(alice, Objective.Kind.HUNT, Set.of("ZOMBIE"), 12);
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertEquals("ready", entry(board(), "daily1").get("state").getAsString());
    }

    private static List<String> objectives(JsonObject o) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("objectives")) out.add(e.getAsString());
        return out;
    }

    @Test
    void everyBoardCardCarriesItsPlainObjectiveNotJustItsFlavourTitle() {
        Member member = join(alice);
        helloBoard(alice);
        ActiveContract daily = placeDaily(member, "e_zombies");
        menus.open(alice, GuildMenus.Screen.MAIN);
        JsonObject b = board();

        assertEquals(List.of(daily.def().objectives().getFirst().text()), objectives(entry(b, "daily1")));
        for (JsonElement e : b.getAsJsonArray("dailies")) {
            List<String> task = objectives(e.getAsJsonObject());
            assertFalse(task.isEmpty(), "daily: " + e);
        }
        if (b.has("weekly")) assertFalse(objectives(b.getAsJsonObject("weekly")).isEmpty());
        if (b.has("bounty")) {
            JsonObject bounty = b.getAsJsonObject("bounty");
            assertEquals(List.of(dev.sirbepy.mc.guild.contract.ObjectiveText.task(guild.events().bounty().objective())), objectives(bounty));
            assertNotEquals(bounty.get("title").getAsString(), objectives(bounty).getFirst(), "the task is not the flavour title");
        }
        if (b.has("grand")) {
            JsonObject grand = b.getAsJsonObject("grand");
            assertEquals(List.of(dev.sirbepy.mc.guild.contract.ObjectiveText.task(guild.events().grandQuest().objective())), objectives(grand));
            assertNotEquals(grand.get("title").getAsString(), objectives(grand).getFirst());
        }
    }

    @Test
    void aRareRequestsObjectiveIsItsRealTask() {
        Member member = join(alice);
        helloBoard(alice);
        ActiveContract rare = placeDaily(member, "r_frogs");
        menus.open(alice, GuildMenus.Screen.MAIN);
        JsonObject d = entry(board(), "daily1");
        assertEquals("rare", d.get("kind").getAsString());
        assertEquals("A rare request: the swamp choir needs singers", d.get("title").getAsString());
        assertEquals(List.of("Breed Frogs twice"), objectives(d));
        assertEquals(2, rare.def().objectives().getFirst().amount());
    }

    @Test
    void theFlatRowAndTheChestSayTheTaskToo() {
        Member member = join(alice);
        helloBoard(alice);
        placeDaily(member, "r_frogs");
        menus.open(alice, GuildMenus.Screen.MAIN);
        List<String> lines = new ArrayList<>();
        row(last(), "daily1").getAsJsonArray("lines").forEach(e -> lines.add(e.getAsString()));
        assertTrue(lines.contains("Task: Breed Frogs twice"), lines.toString());
    }

    @Test
    void aMultiPartContractShowsEachPartsOwnCountSoOnePartCannotHideBehindTheTotal() {
        Member member = join(alice);
        helloBoard(alice);
        member.setWeekly(ActiveContract.fresh(dev.sirbepy.mc.guild.contract.ContractPool.byId("wb_trials"), Rank.B));
        guild.progress(alice, Objective.Kind.HUNT, Set.of("BREEZE"), 8);
        menus.open(alice, GuildMenus.Screen.MAIN);
        List<String> lines = new ArrayList<>();
        row(last(), "weekly").getAsJsonArray("lines").forEach(e -> lines.add(e.getAsString()));
        assertTrue(lines.contains("- Enter the Trial Chambers (shrines don't count): 0 / 1"), lines.toString());
        assertTrue(lines.contains("!- Defeat 8 Breezes: 8 / 8"), lines.toString());

        guild.progress(alice, Objective.Kind.STRUCTURE, Set.of("nova_structures:shrine_biome_tier_4"), 1);
        assertEquals(0, member.weekly().progress(0), "a shrine has Breeze spawners but is not the Trial Chambers");
        guild.progress(alice, Objective.Kind.STRUCTURE, Set.of("minecraft:trial_chambers"), 1);
        assertEquals(1, member.weekly().progress(0));
    }

    @Test
    void aClaimedMultiPartContractShowsEveryPartMetAlthoughTheItemsAreGone() {
        Member member = join(alice);
        helloBoard(alice);
        member.setWeekly(new ActiveContract("we_supply", Rank.E, new int[]{0, 0}, true));
        menus.open(alice, GuildMenus.Screen.MAIN);
        List<String> parts = new ArrayList<>();
        row(last(), "weekly").getAsJsonArray("lines").forEach(e -> parts.add(e.getAsString()));
        parts.removeIf(line -> !line.startsWith("- ") && !line.startsWith("!- "));
        assertEquals(2, parts.size(), parts.toString());
        assertTrue(parts.stream().allMatch(line -> line.startsWith("!- ")), parts.toString());
    }

    @Test
    void aTrialCarriesItsPartsOnlyWhenThereIsOneToDo() {
        Member member = join(alice);
        helloBoard(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        assertFalse(board().getAsJsonObject("trial").has("objectives"), "locked: nothing to do yet");

        member.setReputation(Rank.D.reputation());
        member.setContractsDone(Rank.D.contracts());
        menus.open(alice, GuildMenus.Screen.MAIN);
        JsonObject t = board().getAsJsonObject("trial");
        assertEquals("available", t.get("state").getAsString());
        assertFalse(objectives(t).isEmpty());

        guild.startTrial(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        t = board().getAsJsonObject("trial");
        assertEquals("active", t.get("state").getAsString());
        assertFalse(objectives(t).isEmpty());
    }

    @Test
    void aClaimedDailyIsDoneAndShowsPaper() {
        Member member = join(alice);
        helloBoard(alice);
        placeDaily(member, "e_zombies");
        guild.progress(alice, Objective.Kind.HUNT, Set.of("ZOMBIE"), 12);
        menus.desk().visit(alice, alice.getLocation());

        click(alice, "main", "daily1");

        JsonObject d = entry(board(), "daily1");
        assertEquals("done", d.get("state").getAsString());
        assertEquals("minecraft:paper", d.get("icon").getAsString());
    }

    @Test
    void theHeaderCarriesRankReputationAndTodaysLimits() {
        Member member = join(alice);
        helloBoard(alice);
        member.setReputation(30);
        menus.open(alice, GuildMenus.Screen.MAIN);

        JsonObject b = board();
        assertEquals("E", b.get("rank").getAsString());
        assertEquals("D", b.get("next").getAsString());
        assertEquals(30, b.get("rep").getAsInt());
        assertEquals(Rank.D.reputation(), b.get("repNext").getAsInt());
        assertEquals(Rank.D.contracts(), b.get("contractsNext").getAsInt());
        assertEquals(guild.config().dailyCoinCap(), b.get("coinCap").getAsInt());
        assertEquals(Rank.E.rerolls(), b.get("rerolls").getAsInt());
        assertFalse(b.get("office").getAsBoolean());
        assertEquals("locked", b.getAsJsonObject("trial").get("state").getAsString());
    }

    @Test
    void theGuildmasterBoardOffersTheOffice() {
        join(gm);
        helloBoard(gm);
        menus.open(gm, GuildMenus.Screen.MAIN);
        assertTrue(board().get("office").getAsBoolean());
        assertTrue(hasRow(last(), "office"));
    }

    @Test
    void aBoardThatOverflowsTheLimitFallsBackToTheFlatRowsInsteadOfTheChest() {
        join(alice);
        helloBoard(alice);
        menus.open(alice, GuildMenus.Screen.MAIN);
        JsonObject full = last();
        int withBoard = full.toString().getBytes(StandardCharsets.UTF_8).length;
        JsonObject flat = full.deepCopy();
        flat.remove("board");
        int withoutBoard = flat.toString().getBytes(StandardCharsets.UTF_8).length;
        assertTrue(withBoard > withoutBoard);
        sent.clear();

        GuildChannel snug = new GuildChannel(guild, menus, p -> true,
                (p, bytes) -> sent.add(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()),
                withoutBoard);
        snug.handle(alice, JsonParser.parseString("{\"op\":\"hello\",\"v\":2}").getAsJsonObject());

        assertTrue(snug.send(alice, GuildMenus.Screen.MAIN), "still sent as the mod screen");
        assertFalse(last().has("board"));
        assertTrue(hasRow(last(), "daily0"));
    }

    @Test
    void aScreenOverTheOutgoingLimitIsNotSentAndReportsFalse() {
        GuildChannel tiny = new GuildChannel(guild, menus, p -> true,
                (p, bytes) -> sent.add(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()),
                10);
        join(alice);

        assertFalse(tiny.send(alice, GuildMenus.Screen.MAIN), "the caller opens the chest menu instead");
        assertTrue(sent.isEmpty());
    }
}
