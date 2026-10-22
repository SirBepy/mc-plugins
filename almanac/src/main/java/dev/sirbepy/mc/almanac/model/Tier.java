package dev.sirbepy.mc.almanac.model;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

import java.util.Locale;
import java.util.Optional;

/** Declared rarest first, which is the order the drop engine rolls them in. */
public enum Tier {
    LEGENDARY(NamedTextColor.RED),
    EPIC(NamedTextColor.GOLD),
    RARE(NamedTextColor.LIGHT_PURPLE),
    UNCOMMON(NamedTextColor.AQUA),
    COMMON(NamedTextColor.WHITE);

    private final TextColor color;

    Tier(TextColor color) {
        this.color = color;
    }

    public TextColor color() {
        return color;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Tier> parse(String text) {
        for (Tier tier : values()) {
            if (tier.key().equalsIgnoreCase(text)) {
                return Optional.of(tier);
            }
        }
        return Optional.empty();
    }
}
