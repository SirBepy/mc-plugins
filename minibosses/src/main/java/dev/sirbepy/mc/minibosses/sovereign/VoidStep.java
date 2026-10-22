package dev.sirbepy.mc.minibosses.sovereign;

import dev.sirbepy.mc.minibosses.arena.Arena;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.relic.RelicActive;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The Hollow Crown's active: the wearer steps through the void, a short blink straight ahead along the
 * way they face (the rank sets how far: 7, 9 or 11 blocks), and has a moment of Resistance on arrival.
 * It works in any world and affects no one but the caster; no mob is touched.
 *
 * <p>It never carries anyone anywhere they could not walk. The path is followed in half-block steps at the
 * wearer's own height and stops at the first wall (a block the body would not fit through) or hazard; the
 * landing is the farthest spot along it with solid, safe ground to stand on (at the wearer's height or up
 * to {@value #MAX_DROP} blocks below), two clear blocks above it and not in liquid, fire or a cactus. A
 * wearer inside a registered Guardian arena lands inside it, whatever the range. When no such spot exists
 * the press is refused with a word on the action bar and starts no cooldown.
 */
public final class VoidStep implements RelicActive {

    public static final String NAME = "Void Step";

    /** Particles and sound for a step; a seam so tests can run without a client-visible world. */
    public interface Visuals {
        void play(Player caster, Location from, Location to);
    }

    // Indexed by rank - 1.
    private static final double[] RANGE = {7, 9, 11};
    private static final int[] COOLDOWN_SECONDS = {45, 35, 28};
    /** Resistance I for two seconds on arrival. */
    private static final int RESISTANCE_TICKS = 40;
    private static final int RESISTANCE_AMPLIFIER = 0;
    /** Blocks the landing may be below the wearer's feet. */
    static final int MAX_DROP = 3;
    /** Blocks between the samples along the path; short enough that a one block wall cannot be skipped. */
    private static final double PATH_STEP = 0.5;
    /** A step shorter than this is not worth a cooldown. */
    private static final double MIN_DISTANCE = 1.5;

    /** What the body must not stand in, on or be carried through. */
    private static final Set<Material> HAZARDS = EnumSet.of(Material.FIRE, Material.SOUL_FIRE, Material.LAVA, Material.WATER,
            Material.BUBBLE_COLUMN, Material.COBWEB, Material.POWDER_SNOW, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.CACTUS, Material.MAGMA_BLOCK, Material.CAMPFIRE, Material.SOUL_CAMPFIRE);

    private final Visuals visuals;
    private final ArenaRegistry arenas;

    public VoidStep(Visuals visuals, ArenaRegistry arenas) {
        this.visuals = visuals;
        this.arenas = arenas;
    }

    @Override
    public String guardianId() {
        return SovereignFight.GUARDIAN_ID;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public int cooldownSeconds(int rank) {
        return COOLDOWN_SECONDS[index(rank)];
    }

    @Override
    public void fire(Player player, int rank) {
        tryFire(player, rank);
    }

    @Override
    public boolean tryFire(Player player, int rank) {
        Optional<Location> landing = landing(player.getLocation(), RANGE[index(rank)]);
        if (landing.isEmpty()) {
            player.sendActionBar(Component.text("No safe ground to step to.", NamedTextColor.GRAY));
            return false;
        }
        Location from = player.getLocation();
        player.teleport(landing.get());
        player.setFallDistance(0f);
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, RESISTANCE_TICKS, RESISTANCE_AMPLIFIER,
                false, true, true));
        visuals.play(player, from, landing.get());
        return true;
    }

    /**
     * Where a step of up to {@code range} blocks from {@code start} lands, facing the way {@code start}
     * does, or empty when there is no safe spot along the way.
     */
    Optional<Location> landing(Location start, double range) {
        double yaw = Math.toRadians(start.getYaw());
        Vector ahead = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        int feetY = start.getBlockY();
        Optional<Arena> arena = arenas.all().values().stream().filter(a -> a.contains(start)).findFirst();

        double reach = 0;
        for (double d = PATH_STEP; d <= range; d += PATH_STEP) {
            Location sample = start.clone().add(ahead.clone().multiply(d));
            if (!bodyFits(start.getWorld(), sample, feetY) || (arena.isPresent() && !arena.get().contains(sample))) {
                break;
            }
            reach = d;
        }
        for (double d = reach; d >= MIN_DISTANCE; d -= PATH_STEP) {
            Location column = start.clone().add(ahead.clone().multiply(d));
            Optional<Location> ground = groundIn(start.getWorld(), column, feetY);
            if (ground.isPresent() && (arena.isEmpty() || arena.get().contains(ground.get()))) {
                Location landing = ground.get();
                landing.setYaw(start.getYaw());
                landing.setPitch(start.getPitch());
                return Optional.of(landing);
            }
        }
        return Optional.empty();
    }

    /** Whether a standing body fits through the column at {@code at}: two clear blocks from the wearer's feet. */
    private static boolean bodyFits(World world, Location at, int feetY) {
        return clear(world.getBlockAt(at.getBlockX(), feetY, at.getBlockZ()))
                && clear(world.getBlockAt(at.getBlockX(), feetY + 1, at.getBlockZ()));
    }

    /**
     * The ground in {@code column}: scanning down from the wearer's feet, the first level whose block below is
     * solid and safe with two clear blocks above it. A hazard underfoot, or a block in the way of the drop,
     * ends the search.
     */
    private static Optional<Location> groundIn(World world, Location column, int feetY) {
        int x = column.getBlockX();
        int z = column.getBlockZ();
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            int y = feetY - drop;
            if (!clear(world.getBlockAt(x, y, z)) || !clear(world.getBlockAt(x, y + 1, z))) {
                return Optional.empty();
            }
            Material floor = world.getBlockAt(x, y - 1, z).getType();
            if (floor.isSolid()) {
                return HAZARDS.contains(floor) ? Optional.empty() : Optional.of(new Location(world, x + 0.5, y, z + 0.5));
            }
        }
        return Optional.empty();
    }

    private static boolean clear(Block block) {
        Material type = block.getType();
        return !type.isSolid() && !HAZARDS.contains(type);
    }

    private static int index(int rank) {
        return Math.max(RelicRanks.MIN_RANK, Math.min(RelicRanks.MAX_RANK, rank)) - 1;
    }
}
