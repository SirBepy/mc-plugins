package dev.sirbepy.mc.almanac.model;

import org.bukkit.Material;

import java.util.Locale;
import java.util.Optional;

/** The activity a set belongs to; each has its own drop triggers and its own page in the menu. */
public enum Category {
    FARMING("Farming", Material.WHEAT),
    FISHING("Fishing", Material.FISHING_ROD),
    BREEDING("Breeding", Material.EGG);

    private final String label;
    private final Material icon;

    Category(String label, Material icon) {
        this.label = label;
        this.icon = icon;
    }

    public String label() {
        return label;
    }

    public Material icon() {
        return icon;
    }

    /** The config key, e.g. {@code farming}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Category> parse(String text) {
        for (Category category : values()) {
            if (category.key().equalsIgnoreCase(text)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }
}
