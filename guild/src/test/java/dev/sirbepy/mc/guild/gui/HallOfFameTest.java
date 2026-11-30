package dev.sirbepy.mc.guild.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sirbepy.mc.core.gui.Menu;
import dev.sirbepy.mc.guild.GuildTestBase;
import dev.sirbepy.mc.guild.data.Member;
import dev.sirbepy.mc.guild.events.FirstDragon;
import dev.sirbepy.mc.guild.rank.Rank;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Hall of Fame's holders: the cards the mod screen and the chest menu both draw from. */
class HallOfFameTest extends GuildTestBase {

    private final List<JsonObject> sent = new ArrayList<>();
    private final Set<UUID> modded = new HashSet<>();
    private GuildMenus menus;
    private GuildChannel channel;

    @BeforeEach
    void setUpChannel() {
        menus = new GuildMenus(guild);
        channel = new GuildChannel(guild, menus, p -> modded.contains(p.getUniqueId()),
                (p, bytes) -> sent.add(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()));
        menus.setChannel(channel);
    }

    private static HallEntries.Card card(List<HallEntries.Card> cards, String id) {
        return cards.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    private void hello(org.bukkit.entity.Player p, int version) {
        modded.add(p.getUniqueId());
        channel.onPluginMessageReceived(GuildChannel.CHANNEL, p,
                ("{\"op\":\"hello\",\"v\":" + version + "}").getBytes(StandardCharsets.UTF_8));
    }

    private JsonObject hallCards(String cardId) {
        JsonObject hall = sent.getLast().getAsJsonObject("hall");
        assertNotNull(hall, "the Hall of Fame carries a hall object: " + sent.getLast());
        for (JsonElement s : hall.getAsJsonArray("sections")) {
            for (JsonElement c : s.getAsJsonObject().getAsJsonArray("cards")) {
                if (c.getAsJsonObject().get("id").getAsString().equals(cardId)) return c.getAsJsonObject();
            }
        }
        throw new AssertionError("no card " + cardId);
    }

    @Test
    void aFreshHallListsFourteenUnclaimedCardsInTwoSections() {
        List<HallEntries.Card> cards = new HallEntries(guild).cards();

        assertEquals(14, cards.size());
        assertEquals(7, cards.stream().filter(c -> c.section().equals(HallEntries.FIRSTS)).count());
        assertEquals(7, cards.stream().filter(c -> c.section().equals(HallEntries.RECORDS)).count());
        assertTrue(cards.stream().allMatch(c -> c.state() == HallEntries.State.UNCLAIMED && c.holders().isEmpty()));
    }

    @Test
    void aFirstShowsWhoEarnedItWhenAndInTheRanksColour() {
        join(alice);
        store.claimFirst("first-rank-C", alice.getUniqueId(), "Alice", 0L);

        HallEntries.Card first = card(new HallEntries(guild).cards(), "first:C");

        assertEquals(HallEntries.State.HELD, first.state());
        assertEquals(alice.getUniqueId(), first.holders().getFirst().id());
        assertEquals("Alice", first.holders().getFirst().name());
        assertEquals("1970-01-01 00:00", first.when());
        assertEquals(Rank.C.color().value(), first.color());
        assertEquals("First C-Rank Adventurer", first.title());
    }

    @Test
    void aRecordIsHeldByTheLeaderWithUnitAndTopFive() {
        Member a = join(alice);
        Member g = join(gm);
        a.setContractsDone(212);
        g.setContractsDone(40);

        HallEntries.Card record = card(new HallEntries(guild).cards(), "mostContracts");

        assertEquals(alice.getUniqueId(), record.holders().getFirst().id());
        assertEquals("212 contracts", record.value());
        assertEquals(List.of("1. Alice: 212", "2. ImMijo: 40"), record.table());
    }

    @Test
    void aRecordWithOneIsSingularAndAZeroScoreHoldsNothing() {
        Member a = join(alice);
        a.setContractsDone(1);

        List<HallEntries.Card> cards = new HallEntries(guild).cards();

        assertEquals("1 contract", card(cards, "mostContracts").value());
        assertEquals(HallEntries.State.UNCLAIMED, card(cards, "longestStreak").state());
    }

    @Test
    void theDragonCardListsEveryPartyMemberAndKnowsAnEarlierKill() {
        join(alice);
        join(gm);
        assertEquals(HallEntries.State.UNCLAIMED, card(new HallEntries(guild).cards(), "firstDragon").state());

        new FirstDragon(guild, Logger.getLogger("guild-test")).dragonKilled(List.of(gm.getUniqueId(), alice.getUniqueId()));
        HallEntries.Card dragon = card(new HallEntries(guild).cards(), "firstDragon");
        assertEquals(HallEntries.Kind.DRAGON, dragon.kind());
        assertEquals(List.of("ImMijo", "Alice"), dragon.holders().stream().map(HallEntries.Holder::name).toList());
    }

    @Test
    void anEarlierDragonHasNoHolders() {
        new FirstDragon(guild, Logger.getLogger("guild-test")).endLoaded("world_the_end", true);

        HallEntries.Card dragon = card(new HallEntries(guild).cards(), "firstDragon");

        assertEquals(HallEntries.State.EARLIER, dragon.state());
        assertTrue(dragon.holders().isEmpty());
    }

    // ---- the mod payload ----

    @Test
    void aV2ClientGetsTheHallWithHolderUuidsNamesAndValues() {
        Member a = join(alice);
        a.setContractsDone(212);
        store.claimFirst("first-rank-D", alice.getUniqueId(), "Alice", 0L);
        hello(alice, 2);

        menus.openHallOfFame(alice);

        JsonObject hall = sent.getLast().getAsJsonObject("hall");
        JsonArray sections = hall.getAsJsonArray("sections");
        assertEquals("firsts", sections.get(0).getAsJsonObject().get("id").getAsString());
        assertEquals("records", sections.get(1).getAsJsonObject().get("id").getAsString());
        assertEquals(7, sections.get(0).getAsJsonObject().getAsJsonArray("cards").size());
        assertEquals(7, sections.get(1).getAsJsonObject().getAsJsonArray("cards").size());

        JsonObject record = hallCards("mostContracts");
        assertEquals("record", record.get("kind").getAsString());
        assertEquals("held", record.get("state").getAsString());
        assertEquals("212 contracts", record.get("value").getAsString());
        JsonObject holder = record.getAsJsonArray("holders").get(0).getAsJsonObject();
        assertEquals(alice.getUniqueId().toString(), holder.get("id").getAsString());
        assertEquals("Alice", holder.get("name").getAsString());

        JsonObject first = hallCards("first:D");
        assertEquals("first", first.get("kind").getAsString());
        assertEquals(Rank.D.color().value(), first.get("color").getAsInt());
        assertEquals("minecraft:name_tag", first.get("icon").getAsString());
        assertEquals("unclaimed", hallCards("first:S").get("state").getAsString());
    }

    @Test
    void everyHallCardPointsAtAFlatRowSoAnOlderModStillHasEverything() {
        join(alice);
        hello(alice, 2);
        menus.openHallOfFame(alice);

        JsonObject snapshot = sent.getLast();
        Set<String> rows = new HashSet<>();
        for (JsonElement r : snapshot.getAsJsonArray("rows")) rows.add(r.getAsJsonObject().get("id").getAsString());
        for (JsonElement s : snapshot.getAsJsonObject("hall").getAsJsonArray("sections")) {
            for (JsonElement c : s.getAsJsonObject().getAsJsonArray("cards")) {
                String id = c.getAsJsonObject().get("id").getAsString();
                assertTrue(rows.contains(id), "no flat row for hall card " + id);
            }
        }
    }

    @Test
    void aClientThatPredatesTheBoardGetsNoHallAndKeepsTheRows() {
        join(alice);
        hello(alice, 1);

        menus.openHallOfFame(alice);

        assertFalse(sent.getLast().has("hall"));
        assertFalse(sent.getLast().getAsJsonArray("rows").isEmpty());
    }

    // ---- the chest menu ----

    @Test
    void theChestShowsTheHoldersHeadAndNameAndLeavesAnUnclaimedOneGray() {
        Member a = join(alice);
        a.setContractsDone(212);

        Menu menu = new FameMenus(guild).hallOfFame(alice, (shown, screen) -> { });

        ItemStack head = menu.getInventory().getItem(28);
        assertEquals(Material.PLAYER_HEAD, head.getType());
        assertEquals(alice.getUniqueId(), ((SkullMeta) head.getItemMeta()).getOwnerProfile().getUniqueId());
        String lore = head.getItemMeta().lore().stream()
                .map(l -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(l))
                .reduce("", (x, y) -> x + y + "\n");
        assertTrue(lore.contains("Alice") && lore.contains("212 contracts"), lore);

        assertEquals(Material.GRAY_DYE, menu.getInventory().getItem(10).getType());
        assertEquals(Material.GRAY_DYE, menu.getInventory().getItem(16).getType(), "the unclaimed dragon");
    }
}
