package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Tier;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Config numbers are range-checked at load: bad ones are replaced or clamped, and the log names the key. */
class ConfigValidationTest extends AlmanacTestBase {

    private final List<String> warnings = new ArrayList<>();

    private Logger capture() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    private AlmanacConfig load(String yaml) throws Exception {
        return new AlmanacConfig(YamlConfiguration.loadConfiguration(new java.io.StringReader(yaml)), capture());
    }

    @Test
    void theShippedConfigIsAcceptedWithoutAWarning() throws Exception {
        new AlmanacConfig(resource("config.yml"), capture());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void aChanceAboveOneOrBelowZeroIsClampedAndNamed() throws Exception {
        AlmanacConfig loaded = load("drops:\n  farming: { common: 7.5, uncommon: -0.2, rare: 0.02 }\n  max-final-chance: 2\n");
        assertEquals(1.0, loaded.baseChance(Category.FARMING, Tier.COMMON));
        assertEquals(0.0, loaded.baseChance(Category.FARMING, Tier.UNCOMMON));
        assertEquals(0.02, loaded.baseChance(Category.FARMING, Tier.RARE));
        assertEquals(1.0, loaded.maxFinalChance());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("drops.farming.common")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("drops.max-final-chance")), warnings.toString());
    }

    @Test
    void notANumberFallsBackToTheJarDefault() throws Exception {
        AlmanacConfig loaded = load("bonuses:\n  green-thumb-chance: .nan\nshiny:\n  cap: .inf\n");
        assertEquals(0.10, loaded.greenThumbChance());
        assertEquals(0.25, loaded.shinyCap());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("bonuses.green-thumb-chance")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("shiny.cap")), warnings.toString());
    }

    @Test
    void intervalsStayPositiveAndPricesAndCapsStayNonNegative() throws Exception {
        AlmanacConfig loaded = load("""
                goose: { lay-interval-minutes: 0, reclaim-days: -3 }
                eggs: { price: -50, daily-cap: -1 }
                trade: { request-seconds: -5, idle-seconds: 0, cooldown-hours: -1 }
                aura: { interval-ticks: 0 }
                shiny: { sparkle-interval-ticks: -4 }
                """);
        assertEquals(600L, loaded.gooseLayIntervalMillis(), "0.01 minutes: positive, and short enough for the e2e suite's 0.03");
        assertEquals(0L, loaded.gooseReclaimMillis());
        assertEquals(0.0, loaded.eggPrice());
        assertEquals(0, loaded.eggDailyCap());
        assertEquals(1000L, loaded.tradeRequestMillis());
        assertEquals(1000L, loaded.tradeIdleMillis());
        assertEquals(0L, loaded.tradeCooldownMillis());
        assertEquals(1L, loaded.auraIntervalTicks());
        assertEquals(1L, loaded.sparkleIntervalTicks());
    }

    @Test
    void hugeValuesAreCappedToSaneOnes() throws Exception {
        AlmanacConfig loaded = load("""
                bonuses: { harvesting-arts-multiplier: 1000000, bountiful-harvest-multiplier: 1e30, anglers-instinct-wait-multiplier: 0 }
                eggs: { price: 1e15, daily-cap: 1e12 }
                goose: { scale: 500 }
                """);
        assertEquals(10.0, loaded.harvestingArtsMultiplier());
        assertEquals(10.0, loaded.bountifulHarvestMultiplier());
        assertEquals(0.05, loaded.anglerWaitMultiplier());
        assertEquals(1_000_000.0, loaded.eggPrice());
        assertEquals(100_000, loaded.eggDailyCap());
        assertEquals(4.0, loaded.gooseScale());
    }

    @Test
    void aReloadWithBadNumbersStillAppliesAsOneStepWithClampedValues() throws Exception {
        File folder = dataDir.resolve("Almanac").toFile();
        Files.createDirectories(folder.toPath());
        try (var stream = AlmanacTestBase.class.getClassLoader().getResourceAsStream("sets.yml")) {
            Files.write(new File(folder, "sets.yml").toPath(), stream.readAllBytes());
        }
        Files.writeString(new File(folder, "config.yml").toPath(), "eggs:\n  price: .nan\n  daily-cap: -4\ndrops:\n  farming: { common: 9 }\n");
        assertNull(new Reloader(folder, capture(), service, trades).reload());
        assertEquals(100.0, service.config().eggPrice());
        assertEquals(0, service.config().eggDailyCap());
        assertEquals(1.0, service.config().baseChance(Category.FARMING, Tier.COMMON));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("eggs.price")), warnings.toString());
    }
}
