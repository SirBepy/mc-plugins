package dev.sirbepy.mc.almanac.model;

import java.util.Locale;
import java.util.Optional;

/** A time of day or a weather a piece can be tied to. Rain is true during a thunderstorm too. */
public enum Condition {
    DAWN("dawn"),
    DAY("daytime"),
    DUSK("dusk"),
    NIGHT("night"),
    RAIN("rain"),
    THUNDER("a thunderstorm");

    private final String phrase;

    Condition(String phrase) {
        this.phrase = phrase;
    }

    /** How the hint in a locked piece's lore names it. */
    public String phrase() {
        return phrase;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Condition> parse(String text) {
        for (Condition condition : values()) {
            if (condition.key().equalsIgnoreCase(text.trim())) {
                return Optional.of(condition);
            }
        }
        return Optional.empty();
    }
}
