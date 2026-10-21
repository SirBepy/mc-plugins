package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.model.SetIds;

import java.util.Optional;

/** The one-time unique rewards delivered through {@code /almanac claim}, each tied to the set that earns it. */
public enum Reward {
    ANTLER_HELMET("antler_helmet", SetIds.KEEPER_OF_THE_HERD, "Antlered Helmet"),
    MONUMENT("breeding_monument", SetIds.MASTER_BREEDER, "Breeding Monument"),
    GOLDEN_GOOSE("golden_goose", SetIds.KEEPER_OF_THE_FLOCK, "Golden Goose");

    private final String id;
    private final String setId;
    private final String label;

    Reward(String id, String setId, String label) {
        this.id = id;
        this.setId = setId;
        this.label = label;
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
            if (reward.setId.equals(setId)) {
                return Optional.of(reward);
            }
        }
        return Optional.empty();
    }
}
