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
import java.util.logging.Logger;

/**
 * Every balance number. Reading falls back to the defaults shipped in the jar, so an older config.yml
 * on disk that predates a newly added key still gets a sane value instead of a silent zero.
 */
public final class AlmanacConfig {

    private static final double DAY_SECONDS = 86_400;

    private final Map<Category, Map<Tier, Double>> baseChances = new EnumMap<>(Category.class);
    private final double maxFinalChance;
    private final double missingBias;
    private final long dropLockMillis;
    private final boolean ignoreRestrictions;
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

    private final ConfigurationSection section;
    private final ConfigurationSection defaults;
    private final Logger log;

    public AlmanacConfig(ConfigurationSection section) {
        this(section, Logger.getLogger("Almanac"));
    }

    /**
     * Every number is range-checked: a value that is not a finite number falls back to the jar default, and one
     * outside its range is clamped, each with a warning naming the key. A typo can therefore bend a rate but
     * never poison it with NaN, a negative or a runaway value.
     */
    public AlmanacConfig(ConfigurationSection section, Logger log) {
        this.section = section;
        this.defaults = bundledDefaults();
        this.log = log;
        for (Category category : Category.values()) {
            Map<Tier, Double> tiers = new EnumMap<>(Tier.class);
            for (Tier tier : Tier.values()) {
                tiers.put(tier, number("drops." + category.key() + "." + tier.key(), 0, 1));
            }
            baseChances.put(category, tiers);
        }
        maxFinalChance = number("drops.max-final-chance", 0, 1);
        missingBias = number("drops.missing-bias", 0, 1);
        dropLockMillis = Math.round(number("drops.lock-minutes", 0, 1_440) * 60_000);
        ignoreRestrictions = section.getBoolean("drops.ignore-restrictions", defaults.getBoolean("drops.ignore-restrictions", false));
        breedingCooldownMillis = Math.round(number("breeding.roll-cooldown-seconds", 0, DAY_SECONDS) * 1000);
        anglerWaitMultiplier = number("bonuses.anglers-instinct-wait-multiplier", 0.05, 2);
        greenThumbChance = number("bonuses.green-thumb-chance", 0, 1);
        masterBotanistBonus = number("bonuses.master-botanist-bonus", 0, 1);
        harvestingArtsMultiplier = number("bonuses.harvesting-arts-multiplier", 0, 10);
        bountifulHarvestMultiplier = number("bonuses.bountiful-harvest-multiplier", 0, 10);
        merchantsEyeBonus = number("bonuses.merchants-eye-coin-bonus", 0, 2);
        keeperWoolBonus = number("bonuses.keeper-wool-bonus", 0, 10);
        shinyBase = number("shiny.base", 0, 1);
        shinyGentleHandBonus = number("shiny.gentle-hand-bonus", 0, 1);
        shinyCap = number("shiny.cap", 0, 1);
        shinyInheritance = number("shiny.inheritance-multiplier", 0, 10);
        sparkleIntervalTicks = Math.round(number("shiny.sparkle-interval-ticks", 1, 1200));
        auraIntervalTicks = Math.round(number("aura.interval-ticks", 1, 1200));
        gooseScale = number("goose.scale", 0.1, 4);
        gooseLayIntervalMillis = Math.round(number("goose.lay-interval-minutes", 0.01, 525_600) * 60_000);
        gooseReclaimMillis = Math.round(number("goose.reclaim-days", 0, 365) * 86_400_000L);
        eggPrice = number("eggs.price", 0, 1_000_000);
        eggDailyCap = (int) Math.round(number("eggs.daily-cap", 0, 100_000));
        tradeCooldownMillis = Math.round(number("trade.cooldown-hours", 0, 8_760) * 3_600_000L);
        tradeBlockSameIp = section.getBoolean("trade.block-same-ip", defaults.getBoolean("trade.block-same-ip", true));
        tradeRequestMillis = Math.round(number("trade.request-seconds", 1, 3_600) * 1000);
        tradeIdleMillis = Math.round(number("trade.idle-seconds", 1, 3_600) * 1000);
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

    private double number(String path, double min, double max) {
        double fallback = Math.max(min, Math.min(max, defaults.getDouble(path)));
        double raw = section.getDouble(path, defaults.getDouble(path));
        if (Double.isNaN(raw) || Double.isInfinite(raw)) {
            log.warning("Almanac config: " + path + " is not a finite number, using " + fallback);
            return fallback;
        }
        if (raw < min || raw > max) {
            double clamped = Math.max(min, Math.min(max, raw));
            log.warning("Almanac config: " + path + " = " + raw + " is outside " + min + ".." + max + ", using " + clamped);
            return clamped;
        }
        return raw;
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

    /** After a drop of any kind, that player gets no further drop for this long. */
    public long dropLockMillis() {
        return dropLockMillis;
    }

    /** For test servers: every piece fits every event, whatever the crop, catch, time or weather. */
    public boolean ignoreRestrictions() {
        return ignoreRestrictions;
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
