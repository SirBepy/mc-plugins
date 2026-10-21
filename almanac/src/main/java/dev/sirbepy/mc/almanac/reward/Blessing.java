package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.model.Category;

import java.util.Optional;

/**
 * The Archivist's Blessing: finishing every set of an activity earns its title, aura and cosmetic. The
 * pet-skin pick rides on the breeding blessing. The blessing id is the activity's key, which is also what
 * the player file stores.
 */
public enum Blessing {
    FARMING(Category.FARMING, "verdant_sovereign", "Verdant Sovereign", Aura.VERDANT, Reward.VERDANT_WREATH),
    FISHING(Category.FISHING, "master_of_the_deep", "Master of the Deep", Aura.DEEP, Reward.MARITIME_HAT),
    BREEDING(Category.BREEDING, "shepherd_of_legends", "Shepherd of Legends", Aura.LEGEND, Reward.PASTORAL_HEADPIECE);

    private final Category category;
    private final String titleId;
    private final String title;
    private final Aura aura;
    private final Reward cosmetic;

    Blessing(Category category, String titleId, String title, Aura aura, Reward cosmetic) {
        this.category = category;
        this.titleId = titleId;
        this.title = title;
        this.aura = aura;
        this.cosmetic = cosmetic;
    }

    public Category category() {
        return category;
    }

    /** Stored in the player file and used as the key of the title the player equips. */
    public String id() {
        return category.key();
    }

    public String titleId() {
        return titleId;
    }

    public String title() {
        return title;
    }

    public Aura aura() {
        return aura;
    }

    public Reward cosmetic() {
        return cosmetic;
    }

    public static Optional<Blessing> byId(String id) {
        for (Blessing blessing : values()) {
            if (blessing.id().equals(id)) {
                return Optional.of(blessing);
            }
        }
        return Optional.empty();
    }

    public static Optional<Blessing> byTitleId(String titleId) {
        for (Blessing blessing : values()) {
            if (blessing.titleId.equals(titleId)) {
                return Optional.of(blessing);
            }
        }
        return Optional.empty();
    }
}
