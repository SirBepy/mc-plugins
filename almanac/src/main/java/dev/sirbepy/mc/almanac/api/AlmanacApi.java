package dev.sirbepy.mc.almanac.api;

import java.util.UUID;

/** Registered in the ServicesManager so other plugins can read Almanac state without depending on its internals. */
public interface AlmanacApi {

    /** True when the player owns at least one of every piece of the set. */
    boolean hasSet(UUID player, String setId);

    /** Extra share of coins on fish sales, e.g. 0.10 for +10%; 0 without Merchant's Eye. */
    double merchantBonus(UUID player);
}
