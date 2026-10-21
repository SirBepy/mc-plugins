package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Tier;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogTest extends AlmanacTestBase {

    @Test
    void everySetHasTheSizeTheWishFixed() {
        Map<String, Integer> expected = Map.of(
                "green_thumb", 4, "master_botanist", 4, "harvesting_arts", 4, "bountiful_harvest", 6,
                "anglers_instinct", 4, "merchants_eye", 4,
                "gentle_hand", 4, "master_breeder", 5, "keeper_of_the_flock", 5, "keeper_of_the_herd", 5);
        assertEquals(expected.size(), catalog.sets().size());
        expected.forEach((id, size) -> assertEquals(size, set(id).pieces().size(), id));
    }

    @Test
    void everyConfiguredPieceLoadsWithItsOwnId() {
        // Catalog.parse silently skips a piece with a bad icon or tier or a duplicate id, so the count is the check.
        assertEquals(18 + 8 + 19, catalog.pieces().size());
        assertEquals(catalog.pieces().size(), new HashSet<>(catalog.pieces().stream().map(p -> p.id()).toList()).size());
    }

    @Test
    void bountifulHarvestIsAllRare() {
        assertTrue(set("bountiful_harvest").pieces().stream().allMatch(p -> p.tier() == Tier.RARE));
    }

    @Test
    void everyCategoryAndTierHasSomethingToDrop() {
        for (Category category : Category.values()) {
            for (Tier tier : Tier.values()) {
                assertTrue(!catalog.piecesOf(category, tier).isEmpty(), category + " " + tier);
            }
        }
    }

    @Test
    void aBrokenPieceIsSkippedNotFatal() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("sets.s.category", "farming");
        yaml.set("sets.s.pieces", List.of(
                Map.of("id", "ok", "tier", "common", "icon", "WHEAT"),
                Map.of("id", "badicon", "tier", "common", "icon", "NOT_A_MATERIAL"),
                Map.of("id", "badtier", "tier", "mythic", "icon", "WHEAT"),
                Map.of("id", "blockonly", "tier", "common", "icon", "WATER")));
        Catalog parsed = Catalog.parse(yaml, Logger.getLogger("test"));
        assertEquals(1, parsed.pieces().size());
    }
}
