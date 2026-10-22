package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Condition;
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
        Map<String, Integer> expected = Map.ofEntries(
                Map.entry("green_thumb", 4), Map.entry("master_botanist", 4), Map.entry("harvesting_arts", 4),
                Map.entry("bountiful_harvest", 6), Map.entry("anglers_instinct", 4), Map.entry("merchants_eye", 4),
                Map.entry("tidecallers_hoard", 5), Map.entry("hearthwater_angler", 5),
                Map.entry("gentle_hand", 4), Map.entry("master_breeder", 5), Map.entry("keeper_of_the_flock", 5),
                Map.entry("keeper_of_the_herd", 5));
        assertEquals(expected.size(), catalog.sets().size());
        expected.forEach((id, size) -> assertEquals(size, set(id).pieces().size(), id));
    }

    @Test
    void everyConfiguredPieceLoadsWithItsOwnId() {
        // Catalog.parse silently skips a piece with a bad icon or tier or a duplicate id, so the count is the check.
        assertEquals(18 + 18 + 19, catalog.pieces().size());
        assertEquals(catalog.pieces().size(), new HashSet<>(catalog.pieces().stream().map(p -> p.id()).toList()).size());
    }

    @Test
    void bountifulHarvestIsEpicAndLegendary() {
        assertEquals(3, set("bountiful_harvest").pieces().stream().filter(p -> p.tier() == Tier.EPIC).count());
        assertEquals(3, set("bountiful_harvest").pieces().stream().filter(p -> p.tier() == Tier.LEGENDARY).count());
    }

    @Test
    void everyEpicAndLegendaryPieceNeedsAThunderstormOrADuskRain() {
        for (var piece : catalog.pieces()) {
            if (piece.tier() != Tier.EPIC && piece.tier() != Tier.LEGENDARY) {
                continue;
            }
            assertTrue(!piece.when().isEmpty() && piece.when().stream().allMatch(all ->
                    all.contains(Condition.THUNDER) || all.containsAll(java.util.Set.of(Condition.DUSK, Condition.RAIN))), piece.id());
        }
    }

    @Test
    void everyCropAppearsAsASourceOfSomePiece() {
        var crops = java.util.Set.of("wheat", "carrots", "potatoes", "beetroots", "nether_wart", "cocoa",
                "sweet_berry_bush", "torchflower_crop", "pitcher_crop");
        var covered = catalog.pieces().stream().filter(p -> p.category() == Category.FARMING)
                .flatMap(p -> p.sources().stream()).collect(java.util.stream.Collectors.toSet());
        assertTrue(covered.containsAll(crops), "uncovered: " + crops.stream().filter(c -> !covered.contains(c)).toList());
    }

    @Test
    void everyCategoryHasAboutTheSameNumberOfSetsAndPieces() {
        for (Category category : Category.values()) {
            assertEquals(4, catalog.setsOf(category).size(), category.key());
        }
    }

    @Test
    void everyBiomeGroupAppearsInFishing() {
        var groups = java.util.Set.of("deep_ocean", "ocean", "warm_ocean", "cold", "river", "swamp", "jungle", "caves", "arid", "inland");
        var covered = catalog.pieces().stream().filter(p -> p.category() == Category.FISHING)
                .flatMap(p -> p.biomes().stream()).collect(java.util.stream.Collectors.toSet());
        assertEquals(groups, covered);
    }

    @Test
    void everyFishingPieceHasABiomeAndASource() {
        for (var piece : catalog.pieces()) {
            if (piece.category() == Category.FISHING) {
                assertTrue(!piece.biomes().isEmpty() && !piece.sources().isEmpty(), piece.id());
            }
        }
    }

    @Test
    void everyTimeAndWeatherAppearsInEveryCategory() {
        for (Category category : Category.values()) {
            var seen = catalog.pieces().stream().filter(p -> p.category() == category)
                    .flatMap(p -> p.when().stream()).flatMap(java.util.Set::stream).collect(java.util.stream.Collectors.toSet());
            assertTrue(seen.containsAll(java.util.List.of(Condition.values())), category + " lacks " + java.util.Arrays.stream(Condition.values()).filter(c -> !seen.contains(c)).toList());
        }
    }

    @Test
    void noSingleSourceGivesAWholeSet() {
        for (var set : catalog.sets()) {
            var pieces = set.pieces();
            if (pieces.size() < 2) {
                continue;
            }
            for (String crop : pieces.stream().flatMap(p -> p.sources().stream()).collect(java.util.stream.Collectors.toSet())) {
                assertTrue(pieces.stream().anyMatch(p -> !p.sources().isEmpty() && !p.sources().contains(crop)), set.id() + " from " + crop);
            }
        }
    }

    @Test
    void aLockedPiecesHintNamesTheMomentButNeverTheSource() {
        var piece = piece("ha_harvest_bell");
        assertEquals("dusk and rain", piece.hint());
        assertTrue(!piece.hint().contains("wheat"));
        assertEquals("dawn, or night and rain", piece("mb_orchid_specimen").hint());
    }

    @Test
    void anUnknownConditionSkipsThePiece() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("sets.s.category", "farming");
        yaml.set("sets.s.pieces", List.of(
                Map.of("id", "ok", "tier", "common", "icon", "WHEAT", "when", List.of("dusk+rain")),
                Map.of("id", "bad", "tier", "common", "icon", "WHEAT", "when", List.of("dusk+snow"))));
        assertEquals(1, Catalog.parse(yaml, Logger.getLogger("test")).pieces().size());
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
