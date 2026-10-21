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

    public Messages messages() {
        return messages;
    }
}
