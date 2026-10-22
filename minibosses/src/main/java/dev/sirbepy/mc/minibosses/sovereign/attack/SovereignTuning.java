package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.registry.Tier;

/**
 * Every number the Void Sovereign's attack kit is balanced with, in one place. Damage multiples apply
 * to the boss's own scaled attack damage; per-tier numbers are picked with {@link Tier#by}. Radii here
 * are not scaled with the body, so the distance a fighter must cover to dodge is the same at every tier.
 */
public final class SovereignTuning {

    private SovereignTuning() {
    }

    /**
     * Base damage when the boss has no attack-damage attribute (a test double): the Normal row of the
     * Guardian file. A live Enderman always has the attribute, so this never decides a real hit.
     */
    public static final double FALLBACK_BASE_DAMAGE = 10.0;

    // --- Safe ground: landings, placement and pulls ---

    /** How far {@code SovereignKit.landing} searches around a wanted spot for ground, in blocks. */
    public static final double LANDING_SEARCH_RADIUS = 4.0;
    public static final double LANDING_SEARCH_STEP = 1.0;
    public static final int LANDING_SEARCH_DIRECTIONS = 8;
    /** Tries at a random spot with ground under it before a placement gives up. */
    public static final int PLACE_ATTEMPTS = 16;

    /** The farthest one pull moves a fighter, in blocks. No pull ever overshoots the rift centre. */
    public static final double PULL_STEP_MAX = 2.5;
    /** Times a pull halves its step looking for a destination that is inside the area with ground under it. */
    public static final int PULL_SHORTEN_TRIES = 3;
    /** Blocks between the ground checks along a pull, so a gap in the floor between the ends stops it. */
    public static final double PULL_PATH_SAMPLE = 1.0;
    /** The most a pull may raise or lower a fighter, in blocks. */
    public static final double PULL_MAX_Y_CHANGE = 2.0;
    /** A fighter closer than this to the rift centre is already there and is not pulled. */
    public static final double PULL_MIN_DISTANCE = 0.75;

    // --- Void Mark ---

    public static final double MARK_RADIUS = 2.6;
    public static final double MARK_DAMAGE_MULTIPLE = 0.9;
    /** Ticks the arm is thrust out before the marks are thrown. */
    public static final int MARK_WINDUP_TICKS = 16;
    public static final int MARK_HIT_POSE_TICKS = 30;
    public static final int MARK_RECOVERY_TICKS = 10;
    /** Ticks a slowing debuff lasts on a fighter the detonation caught. */
    public static final int MARK_SLOW_TICKS = 60;
    /** A chained mark is thrown at the next fighter as one detonates: short follow, damage a little lower. */
    public static final int CHAIN_FOLLOW_TICKS = 8;
    public static final double CHAIN_DAMAGE_MULTIPLE = 0.7;
    /** Blocks the orb's flight arcs above the straight line from the hand to the fighter. */
    public static final double ORB_ARC = 1.5;

    /** Ticks the glyph follows its fighter before the circle locks where they stand. */
    public static int markFollowTicks(Tier tier) {
        return tier.by(26, 20, 16);
    }

    /** Ticks the locked circle is warned on the ground before it detonates: the final beat to step out. */
    public static int markLockTicks(Tier tier) {
        return tier.by(18, 14, 12);
    }

    /** Most fighters marked by one cast. */
    public static int markCap(Tier tier) {
        return tier.by(4, 6, 8);
    }

    /** Most chained marks one cast throws, however many detonate; Normal has none. */
    public static int chainCap(Tier tier) {
        return tier.by(0, 2, 3);
    }

    /** Slowness amplifier on a caught fighter (0 is Slowness I). */
    public static int markSlowAmplifier(Tier tier) {
        return tier.by(0, 0, 1);
    }

    /** Ticks of Weakness on a caught fighter; 0 for none. */
    public static int markWeakTicks(Tier tier) {
        return tier.by(0, 50, 70);
    }

    /** Mythic marks leave a void pocket where they detonate. */
    public static boolean hasPockets(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    // --- Void pockets and rift pits (VoidPatches) ---

    public static final double POCKET_RADIUS = 2.0;
    public static final int POCKET_LIFE_TICKS = 50;
    /** Ticks between the damage ticks of a pocket; the first comes this long after it opens. */
    public static final int POCKET_HIT_EVERY_TICKS = 10;
    public static final double POCKET_DAMAGE_MULTIPLE = 0.2;
    /** Most patches (pockets and pits together) alive at once: a newer one pushes out the oldest. */
    public static final int PATCH_MAX = 12;
    public static final int PATCH_DRAW_EVERY_TICKS = 4;

    // --- Rift Collapse ---

    public static final double RIFT_RADIUS = 3.4;
    public static final double RIFT_DAMAGE_MULTIPLE = 1.0;
    /** Rifts keep this far between their centres where there is room, so a gap always stands between them. */
    public static final double RIFT_MIN_SPACING = 7.0;
    /** How far from a fighter a rift centre may fall. */
    public static final double RIFT_SPREAD = 8.0;
    /** Most rifts one cast may mark, every wave and the line together. */
    public static final int RIFT_MAX = 12;
    public static final int RIFT_HIT_POSE_TICKS = 24;
    public static final int RIFT_RECOVERY_TICKS = 14;
    /** Ticks a collapsed rift lingers as a particle pit. */
    public static final int RIFT_PIT_TICKS = 50;

    // Heroic and Mythic travelling line

    public static final double LINE_RIFT_RADIUS = 2.6;
    public static final double LINE_FIRST_DISTANCE = 4.0;
    /** Wider than two line radii, so line rifts do not overlap and nobody is pulled by two. */
    public static final double LINE_SPACING = 5.4;
    /** Ticks between one rift of the line being marked and the next, so the line runs outward. */
    public static final int LINE_STEP_TICKS = 5;

    // Mythic second wave

    public static final int WAVE_COUNT = 3;
    public static final int WAVE_WARN_TICKS = 32;

    /** Ticks each rift is warned on the ground before it collapses; the arms stay raised for all of them. */
    public static int riftWarnTicks(Tier tier) {
        return tier.by(52, 44, 38);
    }

    /** Rifts marked around the fighters, before the line and the second wave. */
    public static int riftCount(Tier tier) {
        return tier.by(3, 4, 5);
    }

    /** Rifts in the travelling line; 0 for Normal. */
    public static int lineRifts(Tier tier) {
        return tier.by(0, 3, 4);
    }

    public static boolean hasSecondWave(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    // --- Mark into Collapse ---

    /** Chance that a combo's mark is followed straight away by a collapse. */
    public static final double COMBO_CHAIN_CHANCE = 0.6;

    // --- Phases ---

    /** Weight of Void Mark and Rift Collapse in every pool they share. */
    public static final int CORE_WEIGHT = 3;
    public static final int COMBO_WEIGHT_UNMOORED = 2;
    public static final int COMBO_WEIGHT_COLLAPSING = 3;

    /** Ticks between attacks in phase {@code phase} (0 veiled, 1 unmoored, 2 collapsing). */
    public static int gapTicks(Tier tier, int phase) {
        int[] gaps = tier.by(new int[] {50, 40, 32}, new int[] {42, 34, 26}, new int[] {34, 28, 20});
        return gaps[phase];
    }
}
