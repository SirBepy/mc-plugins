package dev.sirbepy.mc.almanac.drop;

import dev.sirbepy.mc.almanac.model.Condition;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * What the world looked like at the moment of one drop event: the crop, catch or baby that triggered it, the
 * biome group it happened in and which times and weathers were true. A piece is eligible only when its source,
 * biome and condition all match.
 */
public record DropContext(String source, String biome, Set<Condition> active, boolean matchesAll) {

    // Vanilla day ticks. Dusk and dawn are the short bands around sunset and sunrise, night is the monster stretch.
    private static final int DAWN_FROM = 23_000;
    private static final int DAY_FROM = 1_000;
    private static final int DUSK_FROM = 12_000;
    private static final int NIGHT_FROM = 14_000;

    /** Every group {@link #biomeGroup} can return, so sets.yml biomes can be checked against it. */
    public static final Set<String> BIOME_GROUPS = Set.of(
            "deep_ocean", "warm_ocean", "cold", "river", "swamp", "jungle", "ocean", "caves", "arid", "inland");

    /** Bypasses every source, biome and condition check, for admin tools and tests that want the whole pool. */
    public static DropContext any() {
        return new DropContext("", "", EnumSet.noneOf(Condition.class), true);
    }

    /** The Nether and the End have no day clock (their time never advances), so they read the overworld's. */
    public static DropContext of(Location where, String source) {
        World world = where.getWorld();
        World clock = world.getEnvironment() == World.Environment.NORMAL ? world : overworld(world);
        return new DropContext(source.toLowerCase(Locale.ROOT), biomeGroup(world.getBiome(where).getKey().toString()),
                conditions(clock.getTime(), clock.hasStorm(), clock.isThundering()), false);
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
        // Thunder counts as rain even if the world reports thundering without a storm, so rain
        // pieces are never locked out of a thunderstorm.
        if (storm || thunder) {
            now.add(Condition.RAIN);
        }
        if (thunder) {
            now.add(Condition.THUNDER);
        }
        return now;
    }

    /**
     * Folds a biome key into one of ten groups by name, so a datapack's biomes (Terralith's ice marsh, warm
     * rivers) land in the right group without being listed one by one. The order matters: the first match wins,
     * so a frozen river is cold and a deep warm ocean is deep_ocean.
     */
    public static String biomeGroup(String key) {
        String name = key.substring(key.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        if (name.contains("deep") && name.contains("ocean")) {
            return "deep_ocean";
        }
        if (name.contains("warm_ocean") && !name.contains("lukewarm")) {
            return "warm_ocean";
        }
        if (name.contains("frozen") || name.contains("snow") || name.contains("ice") || name.contains("glacier")) {
            return "cold";
        }
        if (name.contains("river")) {
            return "river";
        }
        if (name.contains("swamp") || name.contains("mangrove") || name.contains("marsh") || name.contains("bog")) {
            return "swamp";
        }
        if (name.contains("jungle") || name.contains("bamboo")) {
            return "jungle";
        }
        if (name.contains("ocean")) {
            return "ocean";
        }
        if (name.contains("cave") || name.contains("lush") || name.contains("dripstone")) {
            return "caves";
        }
        if (name.contains("desert") || name.contains("badlands") || name.contains("mesa") || name.contains("savanna")) {
            return "arid";
        }
        return "inland";
    }

    private static World overworld(World fallback) {
        return org.bukkit.Bukkit.getWorlds().stream()
                .filter(w -> w.getEnvironment() == World.Environment.NORMAL).findFirst().orElse(fallback);
    }
}
