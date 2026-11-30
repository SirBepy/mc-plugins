package dev.sirbepy.mc.treemod;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reading the server's guild:ui snapshot (GuildChannel in the Guild plugin). */
class GuildDataTest {

    static final String SNAPSHOT = """
            {"type":"guild","v":1,"screen":"main","title":"Adventurer's Guild: E-Rank Adventurer",
             "subtitle":[],
             "rows":[
               {"id":"profile","label":"Alice","clickable":true,"lines":["E-Rank Adventurer","!Click for your titles"]},
               {"id":"info","label":"The Guild","clickable":true,"lines":["Members: 1"]},
               {"id":"activity","label":"Hunting Season (running)","clickable":false,"lines":["Your score: 3"]}]}
            """;

    static GuildData parse(String json) {
        return GuildData.parse(JsonParser.parseString(json).getAsJsonObject());
    }

    @Test
    void readsEveryFieldTheScreenDraws() {
        GuildData data = parse(SNAPSHOT);
        assertEquals("main", data.screen());
        assertEquals("Adventurer's Guild: E-Rank Adventurer", data.title());
        assertTrue(data.subtitle().isEmpty());
        assertEquals(3, data.rows().size());
        assertEquals("profile", data.rows().get(0).id());
        assertEquals("Alice", data.rows().get(0).label());
        assertTrue(data.rows().get(0).clickable());
        assertEquals(2, data.rows().get(0).lines().size());
        assertFalse(data.rows().get(2).clickable(), "an info-only row (the running activity) isn't clickable");
    }

    /** What GuildBoard in the Guild plugin sends on the main screen to a client that said hello with v2. */
    static final String BOARD_SNAPSHOT = """
            {"type":"guild","v":1,"screen":"main","title":"Adventurer's Guild: C-Rank Adventurer","subtitle":[],
             "board":{"rank":"C","rankColor":5636095,"name":"Žana","next":"B","rep":612,"repNext":1000,
               "contracts":31,"contractsNext":45,"coinsToday":40,"coinCap":2000,"levelsToday":2,"levelCap":15,
               "rerolls":1,"commissions":2,"office":false,"warp":"/warp guild",
               "dailies":[
                 {"id":"daily0","kind":"daily","title":"Catch 16 things while fishing","icon":"minecraft:fishing_rod",
                  "rank":"D","progress":7,"goal":16,"visit":false,"state":"progress","coins":35,"repReward":14,"levels":1,"bundle":false},
                 {"id":"daily1","kind":"rare","title":"Glow ink","icon":"minecraft:glow_ink_sac","rank":"C","progress":5,"goal":5,
                  "visit":false,"state":"ready","coins":100,"repReward":36,"levels":2,"bundle":true,
                  "objectives":["Defeat 5 Glow Squid"]},
                 {"id":"daily2","kind":"daily","title":"Descend into a crypt","rank":"C","progress":0,"goal":1,"visit":true,
                  "coins":50,"repReward":18,"levels":2}],
               "weekly":{"id":"weekly","kind":"weekly","title":"Sea Watch","icon":"minecraft:prismarine_shard","rank":"C",
                  "progress":8,"goal":20,"state":"progress","coins":250,"repReward":72,"levels":5},
               "bounty":{"id":"bounty","title":"Wanted: the phantom flock","icon":"minecraft:phantom_membrane","rank":"C",
                  "progress":2,"goal":6,"state":"progress","claimedBy":"","endsIn":"2d 4h","coins":240,"repReward":40,"levels":2,
                  "objectives":["Defeat 6 Phantoms"]},
               "grand":{"id":"grand","title":"The Great Harvest","icon":"minecraft:hay_block","total":1240,"goal":2000,
                  "mine":310,"threshold":40,"state":"progress","coins":150,"repReward":30,"levels":3,
                  "objectives":["Harvest 2,000 ripe crops"]},
               "activity":{"id":"activity","title":"Hunting Season","score":3,"endsIn":"2h 5m"},
               "trial":{"id":"trial","label":"Next: B-Rank Adventurer","state":"locked"}},
             "rows":[{"id":"profile","label":"Žana","clickable":true,"lines":["C-Rank Adventurer"]},
                     {"id":"daily0","label":"Catch 16 things while fishing","clickable":true,"lines":[]}]}
            """;

    @Test
    void aSnapshotWithoutABoardHasNone() {
        assertNull(parse(SNAPSHOT).board());
    }

    @Test
    void readsTheBoardHeaderAndEveryEntry() {
        GuildData.Board b = parse(BOARD_SNAPSHOT).board();
        assertEquals("Žana", b.name());
        assertEquals("C", b.rank());
        assertEquals(0xFF000000 | 5636095, b.rankColor(), "the server's RGB gets an opaque alpha for fill()");
        assertEquals("B", b.next());
        assertEquals(612, b.rep());
        assertEquals(1000, b.repNext());
        assertEquals(45, b.contractsNext());
        assertEquals(2000, b.coinCap());
        assertEquals(2, b.commissions());
        assertEquals("/warp guild", b.warp());
        assertEquals(3, b.dailies().size());
        GuildData.Entry fishing = b.dailies().getFirst();
        assertEquals("daily0", fishing.id());
        assertEquals("minecraft:fishing_rod", fishing.icon());
        assertEquals(7, fishing.progress());
        assertEquals(16, fishing.goal());
        assertEquals(35, fishing.coins());
        assertEquals(14, fishing.repReward());
        assertEquals("rare", b.dailies().get(1).kind());
        assertEquals("ready", b.dailies().get(1).state());
        assertTrue(b.dailies().get(1).bundle());
        assertTrue(b.dailies().get(2).visit());
        assertEquals("Sea Watch", b.weekly().title());
        assertEquals("2d 4h", b.bounty().endsIn());
        assertEquals(310, b.grand().mine());
        assertEquals(40, b.grand().threshold());
        assertEquals("Hunting Season", b.activity().title());
        assertEquals("locked", b.trial().state());
        assertNull(b.featured(), "an absent optional entry is null, not an empty one");
    }

    @Test
    void readsTheObjectivesAndAnOlderServerWithoutThemGivesEmptyLists() {
        GuildData.Board b = parse(BOARD_SNAPSHOT).board();
        assertEquals(List.of("Defeat 5 Glow Squid"), b.dailies().get(1).objectives());
        assertEquals(List.of("Defeat 6 Phantoms"), b.bounty().objectives());
        assertEquals(List.of("Harvest 2,000 ripe crops"), b.grand().objectives());
        assertTrue(b.dailies().getFirst().objectives().isEmpty(), "not sent: empty, so the card keeps its title");
        assertTrue(b.weekly().objectives().isEmpty());
        assertTrue(b.trial().objectives().isEmpty());
    }

    @Test
    void aHalfSentEntryReadsAsProgressNeverClaimable() {
        GuildData.Entry crypt = parse(BOARD_SNAPSHOT).board().dailies().get(2);
        assertEquals("progress", crypt.state(), "no state sent");
        assertNull(crypt.icon(), "no icon sent: the screen shows a barrier");
    }

    @Test
    void everyBoardEntryIdHasAFlatRowForItsTooltipAndClick() {
        GuildData data = parse(BOARD_SNAPSHOT);
        assertEquals("daily0", data.rows().get(1).id());
        assertEquals(data.board().dailies().getFirst().id(), data.rows().get(1).id());
    }

    @Test
    void aBoardWithMissingFieldsStillParses() {
        GuildData data = parse("{\"type\":\"guild\",\"v\":1,\"screen\":\"main\",\"board\":{}}");
        assertTrue(data.board().dailies().isEmpty());
        assertNull(data.board().trial());
        assertEquals("", data.board().next());
    }

    /** What the Guild plugin's hall object carries on the Hall of Fame screen for a client that said hello with v2. */
    static final String HALL_SNAPSHOT = """
            {"type":"guild","v":1,"screen":"hallOfFame","title":"The Hall of Fame","subtitle":["Kept by Pip."],
             "hall":{"sections":[
               {"id":"firsts","title":"FIRSTS","note":"never change hands","cards":[
                 {"id":"first:D","kind":"first","title":"First D-Rank Adventurer","icon":"minecraft:name_tag","color":5635925,
                  "state":"held","holders":[{"id":"234a3756-c98e-4122-9289-a1dcceb2a0b8","name":"Žana"}],
                  "value":"","when":"2026-10-08 12:00","table":[]},
                 {"id":"first:S","kind":"first","title":"First S-Rank Adventurer","icon":"minecraft:name_tag","color":16755200,
                  "state":"unclaimed","holders":[],"value":"","when":"","table":[]}]},
               {"id":"records","title":"RECORDS","note":"change hands","cards":[
                 {"id":"mostContracts","kind":"record","title":"Most contracts","icon":"minecraft:writable_book","color":13111610,
                  "state":"held","holders":[{"id":"234a3756-c98e-4122-9289-a1dcceb2a0b8","name":"Žana"}],
                  "value":"212 contracts","when":"","table":["1. Žana: 212","2. Alice: 40"]}]}]},
             "rows":[{"id":"firstDragon","label":"The First Dragon","clickable":false,"lines":["Unclaimed. Yet."]}]}
            """;

    @Test
    void readsTheHallSectionsCardsAndHolders() {
        GuildData.Hall hall = parse(HALL_SNAPSHOT).hall();
        assertEquals(2, hall.sections().size());
        assertEquals("FIRSTS", hall.sections().get(0).title());
        GuildData.Card first = hall.sections().get(0).cards().get(0);
        assertEquals("first:D", first.id());
        assertEquals("held", first.state());
        assertEquals("234a3756-c98e-4122-9289-a1dcceb2a0b8", first.holders().get(0).id());
        assertEquals("Žana", first.holders().get(0).name());
        assertEquals("2026-10-08 12:00", first.when());
        assertEquals(0xFF000000 | 5635925, first.color());
        GuildData.Card record = hall.sections().get(1).cards().get(0);
        assertEquals("212 contracts", record.value());
        assertEquals(java.util.List.of("1. Žana: 212", "2. Alice: 40"), record.table());
        assertEquals("unclaimed", hall.sections().get(0).cards().get(1).state());
        assertTrue(hall.sections().get(0).cards().get(1).holders().isEmpty());
    }

    @Test
    void anOlderServersHallOfFameHasNoHallAndKeepsItsRows() {
        GuildData data = parse("{\"type\":\"guild\",\"v\":1,\"screen\":\"hallOfFame\",\"title\":\"The Hall of Fame\",\"subtitle\":[],"
                + "\"rows\":[{\"id\":\"firstDragon\",\"label\":\"The First Dragon\",\"clickable\":false,\"lines\":[\"Unclaimed. Yet.\"]}]}");
        assertNull(data.hall());
        assertEquals("firstDragon", data.rows().get(0).id());
    }

    @Test
    void aHallCardWithMissingFieldsStillParsesAsUnclaimed() {
        GuildData data = parse("{\"type\":\"guild\",\"v\":1,\"screen\":\"hallOfFame\",\"hall\":{\"sections\":[{\"cards\":[{\"id\":\"x\"}]}]}}");
        GuildData.Card card = data.hall().sections().get(0).cards().get(0);
        assertEquals("unclaimed", card.state());
        assertTrue(card.holders().isEmpty());
        assertEquals("", card.value());
    }

    @Test
    void unknownMessagesAndVersionsAreIgnored() {
        assertNull(parse(SNAPSHOT.replace("\"v\":1", "\"v\":2")));
        assertNull(parse("{\"type\":\"hub\",\"v\":1}"));
    }
}
