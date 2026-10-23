package dev.sirbepy.mc.treemod;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reading the server's almanac:ui snapshot (AlmanacSnapshot in the Almanac plugin). */
class AlmanacDataTest {

    static final String SNAPSHOT = """
            {"type":"almanac","v":1,"categories":[
              {"id":"farming","name":"Farming","icon":"minecraft:wheat","sets":[
                {"id":"green_thumb","name":"Green Thumb","bonus":"Extra items.","owned":1,"total":2,"complete":false,"pieces":[
                  {"id":"gt_trowel","name":"Worn Trowel","tier":"common","count":2,"icon":"minecraft:iron_shovel",
                   "description":"Polished.","soulbound":false},
                  {"id":"gt_seed_pouch","name":"Mossy Seed Pouch","tier":"common","count":0,"hint":"at dawn, or at dusk"}]}]},
              {"id":"fishing","name":"Fishing","icon":"minecraft:fishing_rod","sets":[]}]}
            """;

    static AlmanacData parse(String json) {
        return AlmanacData.parse(JsonParser.parseString(json).getAsJsonObject());
    }

    @Test
    void readsEveryFieldTheScreenDraws() {
        AlmanacData data = parse(SNAPSHOT);
        assertEquals(2, data.categories().size());
        AlmanacData.Category farming = data.categories().get(0);
        assertEquals("farming", farming.id());
        assertEquals("Farming", farming.name());
        assertEquals("minecraft:wheat", farming.icon());
        AlmanacData.PieceSet set = farming.sets().get(0);
        assertEquals("Green Thumb", set.name());
        assertEquals(1, set.owned());
        assertEquals(2, set.total());
        assertFalse(set.complete());

        AlmanacData.Piece owned = set.pieces().get(0);
        assertEquals(2, owned.count());
        assertEquals("common", owned.tier());
        assertEquals("minecraft:iron_shovel", owned.icon());
        assertEquals("Polished.", owned.description());
        assertNull(owned.hint());
    }

    @Test
    void aLockedPieceHasAHintAndNoIconOrDescription() {
        AlmanacData.Piece locked = parse(SNAPSHOT).categories().get(0).sets().get(0).pieces().get(1);
        assertEquals(0, locked.count());
        assertEquals("at dawn, or at dusk", locked.hint());
        assertNull(locked.icon());
        assertNull(locked.description());
        assertFalse(locked.soulbound());
        assertTrue(parse(SNAPSHOT).categories().get(1).sets().isEmpty());
    }

    @Test
    void unknownMessagesAndVersionsAreIgnored() {
        assertNull(parse(SNAPSHOT.replace("\"v\":1", "\"v\":2")));
        assertNull(parse("{\"type\":\"guild\",\"v\":1}"));
    }
}
