package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.SetIds;

import java.util.Optional;

/**
 * The one-time unique rewards delivered through {@code /almanac claim}. Each is earned either by one set
 * or, for the Archivist's Blessing cosmetics, by finishing every set of an activity.
 */
public enum Reward {
    ANTLER_HELMET("antler_helmet", SetIds.KEEPER_OF_THE_HERD, "Antlered Helmet"),
    MONUMENT("breeding_monument", SetIds.MASTER_BREEDER, "Breeding Monument"),
    GOLDEN_GOOSE("golden_goose", SetIds.KEEPER_OF_THE_FLOCK, "Golden Goose"),
    VERDANT_WREATH("verdant_wreath", Category.FARMING, "Wheat-and-Vine Wreath"),
    MARITIME_HAT("maritime_hat", Category.FISHING, "Maritime Hat"),
    PASTORAL_HEADPIECE("pastoral_headpiece", Category.BREEDING, "Pastoral Headpiece");

    private final String id;
    private final String setId;
    private final Category completion;
    private final String label;

    Reward(String id, String setId, String label) {
        this.id = id;
        this.setId = setId;
        this.completion = null;
        this.label = label;
    }

    Reward(String id, Category completion, String label) {
        this.id = id;
        this.setId = null;
        this.completion = completion;
        this.label = label;
    }

    /** The activity whose every set earns this reward, or null when one set does. */
    public Category completion() {
        return completion;
    }

    public boolean isCosmetic() {
        return completion != null;
    }

    public String id() {
        return id;
    }

    public String setId() {
        return setId;
    }

    public String label() {
        return label;
    }

    public static Optional<Reward> byId(String id) {
        for (Reward reward : values()) {
            if (reward.id.equals(id)) {
                return Optional.of(reward);
            }
        }
        return Optional.empty();
    }

    /** The reward a set earns, if any. */
    public static Optional<Reward> forSet(String setId) {
        for (Reward reward : values()) {
            if (setId.equals(reward.setId)) {
                return Optional.of(reward);
            }
        }
        return Optional.empty();
    }
}
