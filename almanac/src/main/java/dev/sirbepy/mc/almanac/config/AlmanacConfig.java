package dev.sirbepy.mc.almanac.config;

import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Tier;
import dev.sirbepy.mc.core.Messages;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

/**
 * Every balance number. Reading falls back to the defaults shipped in the jar, so an older config.yml
 * on disk that predates a newly added key still gets a sane value instead of a silent zero.
 */
public final class AlmanacConfig {

    private final Map<Category, Map<Tier, Double>> baseChances = new EnumMap<>(Category.class);
    private final double maxFinalChance;
    private final double missingBias;
    private final long breedingCooldownMillis;
    private final double anglerWaitMultiplier;
    private final double greenThumbChance;
    private final double masterBotanistBonus;
    private final double harvestingArtsMultiplier;
    private final double bountifulHarvestMultiplier;
    private final double merchantsEyeBonus;
    private final double keeperWoolBonus;
    private final double shinyBase;
    private final double shinyGentleHandBonus;
    private final double shinyCap;
    private final double shinyInheritance;
    private final long sparkleIntervalTicks;
    private final long auraIntervalTicks;
    private final double gooseScale;
    private final long gooseLayIntervalMillis;
    private final long gooseReclaimMillis;
    private final double eggPrice;
    private final int eggDailyCap;
    private final long tradeCooldownMillis;
    private final boolean tradeBlockSameIp;
    private final long tradeRequestMillis;
    private final long tradeIdleMillis;
    private final Messages messages;

    public AlmanacConfig(ConfigurationSection section) {
        ConfigurationSection defaults = bundledDefaults();
        for (Category category : Category.values()) {
            Map<Tier, Double> tiers = new EnumMap<>(Tier.class);
            for (Tier tier : Tier.values()) {
                tiers.put(tier, number(section, defaults, "drops." + category.key() + "." + tier.key()));
            }
            baseChances.put(category, tiers);
        }
        maxFinalChance = number(section, defaults, "drops.max-final-chance");
        missingBias = number(section, defaults, "drops.missing-bias");
        breedingCooldownMillis = Math.round(number(section, defaults, "breeding.roll-cooldown-seconds") * 1000);
        anglerWaitMultiplier = number(section, defaults, "bonuses.anglers-instinct-wait-multiplier");
        greenThumbChance = number(section, defaults, "bonuses.green-thumb-chance");
        masterBotanistBonus = number(section, defaults, "bonuses.master-botanist-bonus");
        harvestingArtsMultiplier = number(section, defaults, "bonuses.harvesting-arts-multiplier");
        bountifulHarvestMultiplier = number(section, defaults, "bonuses.bountiful-harvest-multiplier");
        merchantsEyeBonus = number(section, defaults, "bonuses.merchants-eye-coin-bonus");
        keeperWoolBonus = number(section, defaults, "bonuses.keeper-wool-bonus");
        shinyBase = number(section, defaults, "shiny.base");
        shinyGentleHandBonus = number(section, defaults, "shiny.gentle-hand-bonus");
        shinyCap = number(section, defaults, "shiny.cap");
        shinyInheritance = number(section, defaults, "shiny.inheritance-multiplier");
        sparkleIntervalTicks = Math.max(1, Math.round(number(section, defaults, "shiny.sparkle-interval-ticks")));
        auraIntervalTicks = Math.max(1, Math.round(number(section, defaults, "aura.interval-ticks")));
        gooseScale = number(section, defaults, "goose.scale");
        gooseLayIntervalMillis = Math.round(number(section, defaults, "goose.lay-interval-minutes") * 60_000);
        gooseReclaimMillis = Math.round(number(section, defaults, "goose.reclaim-days") * 86_400_000L);
        eggPrice = number(section, defaults, "eggs.price");
        eggDailyCap = (int) Math.round(number(section, defaults, "eggs.daily-cap"));
        tradeCooldownMillis = Math.round(number(section, defaults, "trade.cooldown-hours") * 3_600_000L);
        tradeBlockSameIp = section.getBoolean("trade.block-same-ip", defaults.getBoolean("trade.block-same-ip", true));
        tradeRequestMillis = Math.round(number(section, defaults, "trade.request-seconds") * 1000);
        tradeIdleMillis = Math.round(number(section, defaults, "trade.idle-seconds") * 1000);
        messages = new Messages(mergedMessages(section, defaults));
    }

    /** Defaults first, then the owner's edits on top, so a message added in a later release still exists. */
    private static ConfigurationSection mergedMessages(ConfigurationSection section, ConfigurationSection defaults) {
        YamlConfiguration merged = new YamlConfiguration();
        for (ConfigurationSection source : new ConfigurationSection[] {defaults, section}) {
            ConfigurationSection messages = source.getConfigurationSection("messages");
            if (messages == null) {
                continue;
            }
            for (String key : messages.getKeys(true)) {
                if (messages.isString(key)) {
                    merged.set(key, messages.getString(key));
                }
            }
        }
        return merged;
    }

    private static double number(ConfigurationSection section, ConfigurationSection defaults, String path) {
        return section.getDouble(path, defaults.getDouble(path));
    }

    private static ConfigurationSection bundledDefaults() {
        InputStream stream = AlmanacConfig.class.getClassLoader().getResourceAsStream("config.yml");
        if (stream == null) {
            return new YamlConfiguration();
        }
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    public double baseChance(Category category, Tier tier) {
        return baseChances.get(category).get(tier);
    }

    public double maxFinalChance() {
        return maxFinalChance;
    }

    public double missingBias() {
        return missingBias;
    }

    public long breedingCooldownMillis() {
        return breedingCooldownMillis;
    }

    public double anglerWaitMultiplier() {
        return anglerWaitMultiplier;
    }

    public double greenThumbChance() {
        return greenThumbChance;
    }

    public double masterBotanistBonus() {
        return masterBotanistBonus;
    }

    public double harvestingArtsMultiplier() {
        return harvestingArtsMultiplier;
    }

    public double bountifulHarvestMultiplier() {
        return bountifulHarvestMultiplier;
    }

    public double merchantsEyeBonus() {
        return merchantsEyeBonus;
    }

    public double keeperWoolBonus() {
        return keeperWoolBonus;
    }

    public double shinyBase() {
        return shinyBase;
    }

    public double shinyGentleHandBonus() {
        return shinyGentleHandBonus;
    }

    public double shinyCap() {
        return shinyCap;
    }

    public double shinyInheritance() {
        return shinyInheritance;
    }

    /** How often every worn Archivist's Blessing aura puffs. */
    public long auraIntervalTicks() {
        return auraIntervalTicks;
    }

    public long sparkleIntervalTicks() {
        return sparkleIntervalTicks;
    }

    public double gooseScale() {
        return gooseScale;
    }

    public long gooseLayIntervalMillis() {
        return gooseLayIntervalMillis;
    }

    public long gooseReclaimMillis() {
        return gooseReclaimMillis;
    }

    public double eggPrice() {
        return eggPrice;
    }

    public int eggDailyCap() {
        return eggDailyCap;
    }

    /** How long a pair must wait after a completed trade before they can trade again. */
    public long tradeCooldownMillis() {
        return tradeCooldownMillis;
    }

    public boolean tradeBlockSameIp() {
        return tradeBlockSameIp;
    }

    /** How long an unanswered trade request stays open. */
    public long tradeRequestMillis() {
        return tradeRequestMillis;
    }

    /** A trade menu with no click for this long is cancelled. */
    public long tradeIdleMillis() {
        return tradeIdleMillis;
    }

    public Messages messages() {
        return messages;
    }
}
