package dev.sirbepy.mc.almanac;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sirbepy.mc.almanac.gui.AlmanacChannel;
import dev.sirbepy.mc.almanac.gui.AlmanacSnapshot;
import dev.sirbepy.mc.almanac.model.Category;
import org.bukkit.event.inventory.InventoryType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The almanac:ui payload and the choice between it and the chest menu. */
class AlmanacSnapshotTest extends AlmanacTestBase {

    private JsonObject snapshot() {
        return AlmanacSnapshot.build(catalog, service.collection(alice.getUniqueId()));
    }

    private static JsonObject find(JsonObject parent, String array, String id) {
        for (JsonElement e : parent.getAsJsonArray(array)) {
            if (e.getAsJsonObject().get("id").getAsString().equals(id)) {
                return e.getAsJsonObject();
            }
        }
        throw new AssertionError("no " + id + " in " + array);
    }

    private JsonObject pieceJson(JsonObject snapshot, String pieceId) {
        var piece = piece(pieceId);
        JsonObject category = find(snapshot, "categories", piece.category().key());
        return find(find(category, "sets", piece.setId()), "pieces", pieceId);
    }

    @Test
    void listsEveryCategorySetAndPiece() {
        JsonObject root = snapshot();
        assertEquals("almanac", root.get("type").getAsString());
        assertEquals(1, root.get("v").getAsInt());
        assertEquals(Category.values().length, root.getAsJsonArray("categories").size());
        int pieces = 0;
        int sets = 0;
        for (JsonElement c : root.getAsJsonArray("categories")) {
            for (JsonElement s : c.getAsJsonObject().getAsJsonArray("sets")) {
                sets++;
                pieces += s.getAsJsonObject().getAsJsonArray("pieces").size();
            }
        }
        assertEquals(catalog.sets().size(), sets);
        assertEquals(catalog.pieces().size(), pieces);
    }

    @Test
    void anOwnedPieceCarriesItsCountAndDetailsAndTheSetCountsIt() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        JsonObject root = snapshot();

        JsonObject owned = pieceJson(root, "gt_trowel");
        assertEquals(2, owned.get("count").getAsInt());
        assertEquals("Worn Trowel", owned.get("name").getAsString());
        assertEquals("common", owned.get("tier").getAsString());
        assertEquals("minecraft:iron_shovel", owned.get("icon").getAsString());
        assertEquals(piece("gt_trowel").description(), owned.get("description").getAsString());
        assertFalse(owned.has("hint"), "an owned piece needs no hint");

        JsonObject set = find(find(root, "categories", "farming"), "sets", "green_thumb");
        assertEquals(1, set.get("owned").getAsInt(), "a duplicate counts once toward the set");
        assertEquals(4, set.get("total").getAsInt());
        assertFalse(set.get("complete").getAsBoolean());
    }

    @Test
    void aCompleteSetIsMarkedComplete() {
        giveSet(alice, "green_thumb");
        JsonObject set = find(find(snapshot(), "categories", "farming"), "sets", "green_thumb");
        assertEquals(4, set.get("owned").getAsInt());
        assertTrue(set.get("complete").getAsBoolean());
    }

    @Test
    void aLockedPieceShowsOnlyNameTierAndTheTimeHint() {
        JsonObject locked = pieceJson(snapshot(), "gt_trowel");
        assertEquals(0, locked.get("count").getAsInt());
        assertEquals("Worn Trowel", locked.get("name").getAsString());
        assertEquals("common", locked.get("tier").getAsString());
        String hint = piece("gt_trowel").hint();
        assertFalse(hint.isEmpty());
        assertEquals(hint, locked.get("hint").getAsString());
        assertFalse(locked.has("icon"));
        assertFalse(locked.has("description"));
    }

    @Test
    void aLockedPieceLeaksNeitherASourceNorABiome() {
        // Fishing pieces name both: sources [cod, salmon] and biomes [river, ocean, inland].
        String farming = pieceJson(snapshot(), "gt_trowel").toString();
        String fishing = pieceJson(snapshot(), "ai_cork_float").toString();
        for (String leak : List.of("sources", "biomes", "wheat", "carrots", "potatoes")) {
            assertFalse(farming.contains(leak), leak + " in " + farming);
        }
        for (String leak : List.of("sources", "biomes", "cod", "salmon", "river", "ocean", "inland")) {
            assertFalse(fishing.contains(leak), leak + " in " + fishing);
        }
        // Even fully owned, a piece never sends them.
        service.grant(alice.getUniqueId(), piece("ai_cork_float"));
        String owned = pieceJson(snapshot(), "ai_cork_float").toString();
        assertFalse(owned.contains("sources") || owned.contains("biomes"), owned);
    }

    @Test
    void theWholeSnapshotCarriesNoSourceOrBiomeKey() {
        String all = snapshot().toString();
        assertFalse(all.contains("\"sources\""));
        assertFalse(all.contains("\"biomes\""));
        assertNotEquals(-1, all.indexOf("hint"));
    }

    @Test
    void theChannelSendsThePayloadOnlyToAPlayerWhoseClientRegisteredIt() {
        Set<UUID> modded = new HashSet<>();
        List<JsonObject> sent = new ArrayList<>();
        AlmanacChannel channel = channel(modded, sent);
        menus.channel(channel);
        service.grant(alice.getUniqueId(), piece("gt_trowel"));

        menus.open(alice);
        assertTrue(sent.isEmpty(), "no mod, nothing sent");
        assertEquals(InventoryType.CHEST, alice.getOpenInventory().getTopInventory().getType());

        alice.closeInventory();
        modded.add(alice.getUniqueId());
        menus.open(alice);
        assertEquals(1, sent.size());
        assertEquals("almanac", sent.get(0).get("type").getAsString());
        assertEquals(1,pieceJson(sent.get(0), "gt_trowel").get("count").getAsInt());
        assertEquals(InventoryType.CRAFTING, alice.getOpenInventory().getType(), "no chest menu opened");
    }

    @Test
    void backFromTheChestOnlyTitlesMenuStaysInTheChestEvenWithTheMod() {
        Set<UUID> modded = new HashSet<>(Set.of(alice.getUniqueId()));
        List<JsonObject> sent = new ArrayList<>();
        menus.channel(channel(modded, sent));
        menus.openChest(alice);
        assertTrue(sent.isEmpty());
        assertEquals(InventoryType.CHEST, alice.getOpenInventory().getTopInventory().getType());
    }

    @Test
    void aSnapshotOverThePluginMessageLimitOpensTheChestInstead() {
        Set<UUID> modded = new HashSet<>(Set.of(alice.getUniqueId()));
        List<JsonObject> sent = new ArrayList<>();
        menus.channel(new AlmanacChannel(service, p -> modded.contains(p.getUniqueId()),
                (p, bytes) -> sent.add(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()),
                16));

        menus.open(alice);

        assertTrue(sent.isEmpty(), "nothing over the limit is sent");
        assertEquals(InventoryType.CHEST, alice.getOpenInventory().getTopInventory().getType());
    }

    private AlmanacChannel channel(Set<UUID> modded, List<JsonObject> sent) {
        return new AlmanacChannel(service,p -> modded.contains(p.getUniqueId()),
                (p, bytes) -> sent.add(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()));
    }
}
