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

    // --- Cleave into Infernal Pillars ---

    /** Chance that a combo's cleave is followed straight away by a stomp. */
    public static final double COMBO_CHAIN_CHANCE = 0.6;

    // --- Flame Barrage ---

    /** Radius of one barrage circle; not scaled with the body, so the dodge distance is the same at every tier. */
    public static final double BARRAGE_RADIUS = 2.2;
    public static final double BARRAGE_DAMAGE_MULTIPLE = 0.9;
    public static final double BARRAGE_KNOCKBACK_HORIZONTAL = 0.6;
    public static final double BARRAGE_KNOCKBACK_VERTICAL = 0.3;
    public static final int BARRAGE_BURN_TICKS = 30;
    /** Ticks the gauntlet is held out before the first circle is marked. */
    public static final int BARRAGE_THRUST_TICKS = 14;
    /** Ticks the recoil pose is held, counted from the first mark. */
    public static final int BARRAGE_HIT_POSE_TICKS = 30;
    public static final int BARRAGE_RECOVERY_TICKS = 10;
    /** Most circles one cast may mark, both volleys together. */
    public static final int BARRAGE_MAX_SPOTS = 12;
    /** How far from a fighter a circle past the first one on them may fall. */
    public static final double BARRAGE_SPREAD = 4.5;
    /** Ticks from the first volley being marked to the Mythic second volley being marked. */
    public static final int BARRAGE_VOLLEY_GAP_TICKS = 18;
    /** Circles of the Mythic second volley placed where a fighter dodging the first would run to. */
    public static final int BARRAGE_RUN_SPOTS = 2;
    /** Blocks from a fighter to the spot they are guessed to dodge to. */
    public static final double BARRAGE_ESCAPE_DISTANCE = 4.5;
    /** The farthest a Heroic or Mythic circle leads a moving fighter, in blocks. */
    public static final double BARRAGE_LEAD_MAX = 5.0;

    /** Ticks each circle is warned on the ground before it bursts. */
    public static int barrageWarnTicks(Tier tier) {
        return tier.by(44, 36, 30);
    }

    /** Circles marked per volley. */
    public static int barrageSpots(Tier tier) {
        return tier.by(3, 5, 6);
    }

    /** Ticks between one circle of a volley being marked and the next. */
    public static int barrageStaggerTicks(Tier tier) {
        return tier.by(5, 4, 3);
    }

    /** Ticks of a fighter's movement a circle is placed ahead of them; 0 aims at where they stand. */
    public static int barrageLeadTicks(Tier tier) {
        return tier.by(0, 10, 14);
    }

    public static boolean hasSecondVolley(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    // --- Infernal Pillars ---

    /** Radius of one pillar circle; not scaled with the body. */
    public static final double PILLAR_RADIUS = 1.9;
    public static final double PILLAR_DAMAGE_MULTIPLE = 0.8;
    /** Upward speed a pillar gives whoever it catches: a hop, not a launch. */
    public static final double PILLAR_KNOCKUP = 0.7;
    public static final int PILLAR_BURN_TICKS = 30;
    /** Height of the particle column at the moment a pillar erupts, in blocks. */
    public static final double PILLAR_HEIGHT = 5.5;
    /** Ticks the leg is raised before the foot comes down and the circles are marked. */
    public static final int STOMP_WINDUP_TICKS = 16;
    public static final int STOMP_HIT_POSE_TICKS = 24;
    public static final int PILLAR_RECOVERY_TICKS = 12;
    /** Most circles one cast may mark, every wave together. */
    public static final int PILLAR_MAX_SPOTS = 16;
    /** How far from a fighter a circle past the one under each fighter may fall. */
    public static final double PILLAR_SPREAD = 5.0;
    /** Circles are kept this far apart where there is room, so a gap always stands between them. */
    public static final double PILLAR_MIN_SPACING = 4.5;
    public static final int PILLAR_PLACE_ATTEMPTS = 8;

    // Heroic and Mythic travelling line

    /** Blocks from the boss's feet to the first pillar of the line. */
    public static final double LINE_FIRST_DISTANCE = 3.5;
    public static final double LINE_SPACING = 3.0;
    /** Ticks between one pillar of the line being marked and the next, so the line runs outward. */
    public static final int LINE_STEP_TICKS = 3;

    // Mythic second wave

    /** Blocks each second-wave circle sits to the side of the first-wave circle it follows. */
    public static final double WAVE_OFFSET = 3.0;
    public static final int WAVE_WARN_TICKS = 28;

    /** Ticks each circle is warned on the ground before its pillar erupts. */
    public static int pillarWarnTicks(Tier tier) {
        return tier.by(40, 34, 30);
    }

    /** Circles marked around the fighters, before the line and the second wave. */
    public static int pillarSpots(Tier tier) {
        return tier.by(3, 4, 5);
    }

    /** Pillars in the travelling line; 0 for Normal. */
    public static int linePillars(Tier tier) {
        return tier.by(0, 5, 6);
    }

    public static boolean hasSecondWave(Tier tier) {
        return tier == Tier.MYTHIC;
    }

    // --- Ashen Summons ---

    public static final int SUMMON_CAST_TICKS = 40;
    /** Tick of the cast the minions rise on; a cast cut short before it leaves nothing behind. */
    public static final int SUMMON_RISE_TICK = 28;
    public static final int SUMMON_COOLDOWN_TICKS = 300;
    /** Blocks in from the edge of the fight area the minions rise. */
    public static final double SUMMON_EDGE_MARGIN = 3.0;
    /** Radius of the ring drawn where a minion will rise. */
    public static final double SUMMON_RING_RADIUS = 1.2;
    /** Ticks an Ashen minion lives before it crumbles. */
    public static final int MINION_LIFE_TICKS = 400;
    /** Minion attack damage as a share of the boss's own, so it stays modest at every tier. */
    public static final double MINION_DAMAGE_MULTIPLE = 0.25;
    public static final int MINION_RETARGET_TICKS = 20;

    /** Most minions alive at once. */
    public static int minionCap(Tier tier) {
        return tier.by(2, 3, 4);
    }

    /** Minions one cast raises, room allowing. */
    public static int minionsPerCast(Tier tier) {
        return tier.by(2, 2, 3);
    }

    public static double minionHealth(Tier tier) {
        return tier.by(14.0, 18.0, 24.0);
    }

    // --- Furnace Overload ---

    /** Radius of the heat pulse; not scaled with the body. Whoever stands beyond it is untouched. */
    public static final double OVERLOAD_RADIUS = 11.0;
    public static final double OVERLOAD_DAMAGE_MULTIPLE = 1.5;
    public static final double OVERLOAD_KNOCKBACK_HORIZONTAL = 1.3;
    public static final double OVERLOAD_KNOCKBACK_VERTICAL = 0.5;
    public static final int OVERLOAD_BURN_TICKS = 60;
    public static final int OVERLOAD_COOLDOWN_TICKS = 420;
    public static final int OVERLOAD_RECOVERY_TICKS = 16;
    /** Radius of one cooling circle, which the pulse does not reach into. */
    public static final double COOL_RADIUS = 2.4;
    /** Each cooling circle starts within this many blocks of a fighter, so every fighter has one within reach. */
    public static final double COOL_NEAR_FIGHTER = 4.0;
    /** Cooling circles keep this far from the boss and from each other. */
    public static final double COOL_MIN_DISTANCE = 3.0;
    public static final double COOL_MIN_SPACING = 5.5;
    public static final int COOL_PLACE_ATTEMPTS = 10;
    /** The farthest from the boss a cooling circle's centre may be, so the whole circle lies inside the pulse. */
    public static final double COOL_MAX_DISTANCE = OVERLOAD_RADIUS - COOL_RADIUS - 0.5;
    /** Mythic's second pulse: ticks after the first lands, its warning, and its damage multiple. */
    public static final int OVERLOAD_SECOND_DELAY_TICKS = 10;
    public static final int OVERLOAD_SECOND_WARN_TICKS = 40;
    public static final double OVERLOAD_SECOND_DAMAGE_MULTIPLE = 1.2;

    public static int overloadWarnTicks(Tier tier) {
        return tier.by(70, 62, 54);
    }

    public static int coolSpots(Tier tier) {
        return tier.by(3, 3, 4);
    }

    // --- Phases ---

    /** Weight of Cinder Cleave and Flame Barrage in every pool, and of Infernal Pillars where it joins. */
    public static final int CORE_WEIGHT = 3;
    public static final int COMBO_WEIGHT_BLAZING = 2;
    public static final int COMBO_WEIGHT_OVERLOADED = 3;
    public static final int PILLAR_WEIGHT_OVERLOADED = 4;

    /** Weight of Ashen Summons in phase {@code phase}; 0 keeps it out of the pool (Normal's first two phases). */
    public static int summonWeight(Tier tier, int phase) {
        return phase < 2 ? tier.by(0, 1, 2) : tier.by(1, 2, 3);
    }

    public static int overloadWeight(Tier tier) {
        return tier.by(2, 3, 3);
    }

    /** Ticks between attacks in phase {@code phase} (0 smouldering, 1 blazing, 2 overloaded). */
    public static int gapTicks(Tier tier, int phase) {
        int[] gaps = tier.by(new int[] {44, 36, 28}, new int[] {36, 30, 22}, new int[] {28, 24, 18});
        return gaps[phase];
    }
}
