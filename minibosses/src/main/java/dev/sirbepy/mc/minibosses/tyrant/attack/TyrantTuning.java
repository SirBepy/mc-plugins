package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.minibosses.registry.Tier;

/**
 * Every number the Ashen Tyrant's attack kit is balanced with, in one place. Radii and lengths marked
 * "base" are multiplied by the tier's body size ({@code RigMath.tierSize}: 1.0, 1.2, 1.4) where the
 * attack uses them; damage multiples apply to the boss's own scaled attack damage. Per-tier numbers
 * are picked with {@link Tier#by}.
 */
public final class TyrantTuning {

    private TyrantTuning() {
    }

    /**
     * Base damage when the boss has no attack-damage attribute (a test double): the Normal row of
     * the Guardian file. A live Wither Skeleton always has the attribute, so this never decides a real hit.
     */
    public static final double FALLBACK_BASE_DAMAGE = 9.0;

    // --- Cinder Cleave ---

    /** Base reach of the cleave arc, a little past the greatsword's tip. */
    public static final double CLEAVE_RADIUS = 7.0;
    /** Half the width of the arc in degrees: 100, 124 and 140 degrees across. */
    public static double cleaveHalfAngle(Tier tier) {
        return tier.by(50.0, 62.0, 70.0);
    }

    public static final double CLEAVE_DAMAGE_MULTIPLE = 1.3;
    public static final double CLEAVE_KNOCKBACK_HORIZONTAL = 1.1;
    public static final double CLEAVE_KNOCKBACK_VERTICAL = 0.45;
    /** Ticks a struck player keeps burning; the burn is on the player, nothing is set alight in the world. */
    public static final int CLEAVE_BURN_TICKS = 40;
    /** Ticks the boss stays in its hit pose and rooted to the spot after the last cleave of the attack. */
    public static final int CLEAVE_RECOVERY_TICKS = 12;

    public static int cleaveWarnTicks(Tier tier) {
        return tier.by(28, 24, 20);
    }

    /** Heroic and Mythic follow the first swing with a second, re-aimed at whoever is nearest then. */
    public static boolean hasSecondSwing(Tier tier) {
        return tier != Tier.NORMAL;
    }

    /** Ticks the first swing's hit pose is held before the follow-up begins to wind up. */
    public static final int SECOND_SWING_PAUSE_TICKS = 6;
    public static final double SECOND_SWING_DAMAGE_MULTIPLE = 0.8;

    public static int secondSwingWarnTicks(Tier tier) {
        return tier.by(0, 14, 12);
    }

    // Mythic trailing line of embers

    /** Ticks from the first cleave landing to the ember line landing; the line is warned for all of them. */
    public static final int LINE_WARN_TICKS = 24;
    /** Blocks the line runs past the end of the arc, straight ahead of the first swing. */
    public static final double LINE_EXTRA_LENGTH = 6.0;
    /** Half the width of the line in blocks; not scaled with the body, so the dodge width is the same at every tier. */
    public static final double LINE_HALF_WIDTH = 1.5;
    public static final double LINE_DAMAGE_MULTIPLE = 0.8;

    // --- Phases ---

    /** Ticks between attacks in phase {@code phase} (0 smouldering, 1 blazing, 2 overloaded). */
    public static int gapTicks(Tier tier, int phase) {
        int[] gaps = tier.by(new int[] {44, 36, 28}, new int[] {36, 30, 22}, new int[] {28, 24, 18});
        return gaps[phase];
    }
}
