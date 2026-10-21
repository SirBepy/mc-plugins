package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.model.Category;

/**
 * The Archivist's Blessing: finishing every set of an activity earns its title, aura and cosmetic. The
 * pet-skin pick rides on the breeding blessing. The blessing id is the activity's key, which is also what
 * the player file stores.
 */
public enum Blessing {
    FARMING(Category.FARMING, "verdant_sovereign", "Verdant Sovereign", Aura.VERDANT),
    FISHING(Category.FISHING, "master_of_the_deep", "Master of the Deep", Aura.DEEP),
    BREEDING(Category.BREEDING, "shepherd_of_legends", "Shepherd of Legends", Aura.LEGEND);

    private final Category category;
    private final String titleId;
    private final String title;
    private final Aura aura;

    Blessing(Category category, String titleId, String title, Aura aura) {
        this.category = category;
        this.titleId = titleId;
        this.title = title;
        this.aura = aura;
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
}
