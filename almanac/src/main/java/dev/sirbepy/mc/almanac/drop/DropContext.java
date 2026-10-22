package dev.sirbepy.mc.almanac.drop;

import dev.sirbepy.mc.almanac.model.Condition;
import org.bukkit.World;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * What the world looked like at the moment of one drop event: the crop, catch or baby that triggered it and
 * which times and weathers were true. A piece is eligible only when both its source and its condition match.
 */
public record DropContext(String source, Set<Condition> active, boolean matchesAll) {

    // Vanilla day ticks. Dusk and dawn are the short bands around sunset and sunrise, night is the monster stretch.
    private static final int DAWN_FROM = 23_000;
    private static final int DAY_FROM = 1_000;
    private static final int DUSK_FROM = 12_000;
    private static final int NIGHT_FROM = 14_000;

    /** Bypasses every source and condition check, for admin tools and tests that want the whole pool. */
    public static DropContext any() {
        return new DropContext("", EnumSet.noneOf(Condition.class), true);
    }

    /** The Nether and the End have no day clock (their time never advances), so they read the overworld's. */
    public static DropContext of(World world, String source) {
        World clock = world.getEnvironment() == World.Environment.NORMAL ? world : overworld(world);
        return new DropContext(source.toLowerCase(Locale.ROOT), conditions(clock.getTime(), clock.hasStorm(), clock.isThundering()), false);
    }

    public static Set<Condition> conditions(long dayTick, boolean storm, boolean thunder) {
        long t = Math.floorMod(dayTick, 24_000L);
        Set<Condition> now = EnumSet.noneOf(Condition.class);
        if (t >= DAWN_FROM || t < DAY_FROM) {
            now.add(Condition.DAWN);
        } else if (t < DUSK_FROM) {
            now.add(Condition.DAY);
        } else if (t < NIGHT_FROM) {
            now.add(Condition.DUSK);
        } else {
            now.add(Condition.NIGHT);
        }
        if (storm) {
            now.add(Condition.RAIN);
        }
        if (thunder) {
            now.add(Condition.THUNDER);
        }
        return now;
    }

    private static World overworld(World fallback) {
        return org.bukkit.Bukkit.getWorlds().stream()
                .filter(w -> w.getEnvironment() == World.Environment.NORMAL).findFirst().orElse(fallback);
    }
}
