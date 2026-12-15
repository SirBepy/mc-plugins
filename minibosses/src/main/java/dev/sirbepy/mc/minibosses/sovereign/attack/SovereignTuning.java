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
    /** The farthest one outward push moves a fighter, in blocks; it is clamped like a pull. */
    public static final double PUSH_STEP_MAX = 3.0;
    /** A blink never lands closer than this to a fighter: the boss does not appear inside a body. */
    public static final double BLINK_BODY_CLEARANCE = 1.5;
    /** Blocks a player walks in a second: what every pull and every safe pocket is measured against. */
    public static final double WALK_BLOCKS_PER_SECOND = 4.317;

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

    // --- Void Shove ---

    /** The circle round the boss's own body: a fighter in melee reach stands inside it. */
    public static final double SHOVE_RADIUS = 4.5;
    public static final double SHOVE_DAMAGE_MULTIPLE = 0.9;
    /** How far the throw carries a fighter outward; clamped like every push. */
    public static final double SHOVE_PUSH_STEP = 4.0;
    public static final int SHOVE_RECOVERY_TICKS = 12;

    /** Ticks the circle is warned before it lands; longer than a sprint out of it (radius over 0.28 blocks a tick). */
    public static int shoveWarnTicks(Tier tier) {
        return tier.by(28, 24, 20);
    }

    public static int shoveWeight(Tier tier) {
        return tier.by(2, 3, 3);
    }

    // --- Mark into Collapse ---

    /** Chance that a combo's mark is followed straight away by a collapse. */
    public static final double COMBO_CHAIN_CHANCE = 0.6;

    // --- Gravity Well ---

    /** The whole well: every fighter inside it is drawn toward its centre. */
    public static final double WELL_RADIUS = 6.0;
    /** The marked inner ring, the only part of the well that hurts. */
    public static final double WELL_CORE_RADIUS = 2.0;
    public static final double WELL_DAMAGE_MULTIPLE = 0.15;
    public static final int WELL_DAMAGE_EVERY_TICKS = 10;
    /** Ticks between the short steps a well draws a fighter in; the step itself is {@link #wellPullStep}. */
    public static final int WELL_PULL_EVERY_TICKS = 4;
    /** How far from a fighter a well centre may fall. */
    public static final double WELL_SPREAD = 8.0;
    /** Wells keep this far between their centres, a little over two radii, so no fighter stands in two. */
    public static final double WELL_MIN_SPACING = 13.0;
    /** Blocks a drifting well travels per tick toward the farthest fighter; far slower than anyone walks. */
    public static final double WELL_DRIFT_PER_TICK = 0.03;
    /** Ticks before a well closes that a bursting one warns with its ring pulled in. */
    public static final int WELL_BURST_WARN_TICKS = 14;
    public static final int WELL_RECOVERY_TICKS = 14;
    public static final double WELL_PIT_RADIUS = 3.0;
    public static final int WELL_PIT_TICKS = 40;

    /** Ticks each well is warned before it starts to pull: long on Normal. */
    public static int wellWarnTicks(Tier tier) {
        return tier.by(56, 48, 40);
    }

    /** Ticks a well pulls, hurts and stays open. */
    public static int wellActiveTicks(Tier tier) {
        return tier.by(80, 90, 100);
    }

    /** Wells opened by one cast: one, two on Heroic, and one that drifts on Mythic. */
    public static int wellCount(Tier tier) {
        return tier.by(1, 2, 1);
    }

    /**
     * Blocks one pull step draws a fighter in. Together with a drifting well's {@link #WELL_DRIFT_PER_TICK} it
     * is always well below the distance walking covers in the same ticks, so a fighter can always walk out.
     */
    public static double wellPullStep(Tier tier) {
        return tier.by(0.30, 0.40, 0.45);
    }

    public static boolean wellDrifts(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    /** A bursting well throws everyone inside it outward once as it closes. */
    public static boolean wellBursts(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    // --- False Sovereigns ---

    /** The ring the boss and its decoys split onto, centred on where the boss stood. */
    public static final double FALSE_RING_RADIUS = 6.5;
    /** Spots of the split keep this far apart once they are set on the ground. */
    public static final double FALSE_SLOT_MIN_SPACING = 4.0;
    public static final int FALSE_RECOVERY_TICKS = 14;
    public static final int FALSE_COOLDOWN_TICKS = 500;
    /** Ticks a decoy stands before it fires its pulse. */
    public static final int DECOY_LIFE_TICKS = 160;
    public static final double DECOY_HEALTH = 1.0;
    public static final double DECOY_PULSE_RADIUS = 2.6;
    public static final int DECOY_PULSE_WARN_TICKS = 30;
    public static final double DECOY_PULSE_DAMAGE_MULTIPLE = 0.6;
    /** Ticks the folded-arms pose is held as the decoys appear. */
    public static final int DECOY_POSE_TICKS = 24;

    /** Ticks the ring is marked before the boss and its decoys take their places. */
    public static int falseSplitTicks(Tier tier) {
        return tier.by(40, 34, 28);
    }

    /** Most decoys alive at once, and the number one cast makes. */
    public static int decoyCap(Tier tier) {
        return tier.by(2, 3, 4);
    }

    // --- Dimensional Fracture ---

    /** The shockwave reaches this far from the boss: the whole fight area from near its middle. */
    public static final double FRACTURE_RADIUS = 24.0;
    public static final double FRACTURE_POCKET_RADIUS = 2.0;
    /** A safe pocket lies within this of the fighter it is placed for. */
    public static final double FRACTURE_POCKET_NEAR = 6.0;
    public static final double FRACTURE_POCKET_SPACING = 4.5;
    /** A safe pocket keeps this far from the boss's own spot. */
    public static final double FRACTURE_POCKET_BOSS_CLEARANCE = 3.0;
    /** Most pockets one fracture shows, whatever the number of fighters. */
    public static final int FRACTURE_POCKET_MAX = 8;
    public static final int FRACTURE_COOLDOWN_TICKS = 900;
    public static final int FRACTURE_RECOVERY_TICKS = 16;
    public static final int FRACTURE_HIT_POSE_TICKS = 24;
    /** Ticks the shockwave takes to sweep out as particles; the hurt is decided when the warning ends. */
    public static final int FRACTURE_WAVE_TICKS = 12;
    /** Blocks between the particles along a crack. */
    public static final double FRACTURE_CRACK_STEP = 1.0;
    /** Mythic's second fracture: a short pause, a shorter warning, and a lighter blow. */
    public static final int FRACTURE_SECOND_DELAY_TICKS = 20;
    public static final int FRACTURE_SECOND_WARN_TICKS = 60;
    public static final double FRACTURE_SECOND_DAMAGE_MULTIPLE = 0.9;

    /** Ticks the cracks creep out and the pockets are marked before the shockwave. */
    public static int fractureWarnTicks(Tier tier) {
        return tier.by(100, 88, 76);
    }

    public static double fractureDamageMultiple(Tier tier) {
        return tier.by(1.2, 1.3, 1.4);
    }

    /** Pockets the first fracture shows at least, after one for any fighter without one in reach; a later fracture's top-ups may be fewer. */
    public static int fracturePockets(Tier tier) {
        return tier.by(3, 4, 5);
    }

    public static int fractureCracks(Tier tier) {
        return tier.by(8, 10, 12);
    }

    public static boolean hasSecondFracture(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    // --- Blinking between attacks ---

    /** Ticks between the blinks of the walk and engage loop, at least. */
    public static int blinkGapTicks(Tier tier) {
        return tier.by(260, 220, 180);
    }

    /** Ticks between rolls for a blink once the gap has passed. */
    public static final int BLINK_CHECK_EVERY_TICKS = 20;
    public static final double BLINK_CHANCE = 0.4;
    /** How far a flourish blink goes: a short hop to the side, not a leap across the arena. */
    public static final double BLINK_DISTANCE = 5.0;
    public static final double BLINK_SIDE_DEGREES = 55.0;
    /** A flourish blink lands at least this far from every fighter. */
    public static final double BLINK_FIGHTER_CLEARANCE = 4.0;

    // --- Phases ---

    /** Weight of Void Mark and Rift Collapse in every pool they share. */
    public static final int CORE_WEIGHT = 3;
    public static final int COMBO_WEIGHT_UNMOORED = 2;
    public static final int COMBO_WEIGHT_COLLAPSING = 3;

    public static int wellWeight(Tier tier) {
        return tier.by(2, 3, 3);
    }

    /** Low on Normal: a decoy is a puzzle before it is a threat. */
    public static int falseSovereignsWeight(Tier tier) {
        return tier.by(1, 2, 2);
    }

    public static int fractureWeight(Tier tier) {
        return tier.by(2, 3, 3);
    }

    /** Ticks between attacks in phase {@code phase} (0 veiled, 1 unmoored, 2 collapsing). */
    public static int gapTicks(Tier tier, int phase) {
        int[] gaps = tier.by(new int[] {50, 40, 32}, new int[] {42, 34, 26}, new int[] {34, 28, 20});
        return gaps[phase];
    }
}
