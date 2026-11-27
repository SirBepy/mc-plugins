package dev.sirbepy.mc.dragonballs.debt;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The escalating curses a large debt carries (config {@code debt-curse}): tiers sorted by the debt
 * they start at, the highest one the debt reaches applies on its own (tiers do not stack). Unknown
 * effect names are skipped so a typo in the config can't take the whole curse down.
 */
public final class DebtCurse {

    public record Effect(PotionEffectType type, int level) {
        /** "Slowness II"; level 1 prints as "I". */
        public String label() {
            StringBuilder name = new StringBuilder();
            for (String word : type.getKey().getKey().split("_")) {
                if (name.length() > 0) {
                    name.append(' ');
                }
                name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
            return name + " " + roman(level);
        }
    }

    public record Tier(double debt, List<Effect> effects) {
    }

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};

    private final List<Tier> tiers;
    private final int refreshTicks;
    private final int durationTicks;

    public DebtCurse(ConfigurationSection section, List<Map<?, ?>> tierMaps) {
        int refreshSeconds = section == null ? 10 : section.getInt("refresh-seconds", 10);
        int durationSeconds = section == null ? 20 : section.getInt("duration-seconds", 20);
        this.refreshTicks = Math.max(1, refreshSeconds) * 20;
        // Longer than one refresh, or the effect would lapse between visits and flicker.
        this.durationTicks = Math.max(durationSeconds * 20, refreshTicks + 20);
        List<Tier> parsed = new ArrayList<>();
        for (Map<?, ?> map : tierMaps) {
            Tier tier = parseTier(map);
            if (tier != null) {
                parsed.add(tier);
            }
        }
        parsed.sort(Comparator.comparingDouble(Tier::debt));
        this.tiers = List.copyOf(parsed);
    }

    private static Tier parseTier(Map<?, ?> map) {
        if (!(map.get("debt") instanceof Number debt) || debt.doubleValue() <= 0
                || !(map.get("effects") instanceof Map<?, ?> effectMap)) {
            return null;
        }
        List<Effect> effects = new ArrayList<>();
        for (Map.Entry<?, ?> entry : effectMap.entrySet()) {
            NamespacedKey key = NamespacedKey.fromString(String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT));
            PotionEffectType type = key == null ? null : Registry.EFFECT.get(key);
            if (type != null && entry.getValue() instanceof Number level && level.intValue() >= 1) {
                effects.add(new Effect(type, level.intValue()));
            }
        }
        return effects.isEmpty() ? null : new Tier(debt.doubleValue(), List.copyOf(effects));
    }

    /** 0 when the debt is below every threshold, else the 1-based number of the highest tier reached. */
    public int tierFor(double debt) {
        int reached = 0;
        for (int i = 0; i < tiers.size(); i++) {
            if (debt >= tiers.get(i).debt()) {
                reached = i + 1;
            }
        }
        return reached;
    }

    /** The debt at which the next tier starts, or -1 when the debt is already in the highest tier. */
    public double nextThreshold(double debt) {
        int next = tierFor(debt) + 1;
        return next > tiers.size() ? -1 : tier(next).debt();
    }

    public Tier tier(int number) {
        return tiers.get(number - 1);
    }

    public int tierCount() {
        return tiers.size();
    }

    public int refreshTicks() {
        return refreshTicks;
    }

    public int durationTicks() {
        return durationTicks;
    }

    /** "curse tier 2 of 4: Slowness I, Mining Fatigue I", or "no curse" below the first threshold. */
    public String describe(double debt) {
        int number = tierFor(debt);
        if (number == 0) {
            return "no curse";
        }
        return "curse tier " + number + " of " + tiers.size() + ": " + effectLabels(number);
    }

    public String effectLabels(int number) {
        List<String> labels = new ArrayList<>();
        for (Effect effect : tier(number).effects()) {
            labels.add(effect.label());
        }
        return String.join(", ", labels);
    }

    private static String roman(int level) {
        return level >= 1 && level <= ROMAN.length ? ROMAN[level - 1] : String.valueOf(level);
    }
}
