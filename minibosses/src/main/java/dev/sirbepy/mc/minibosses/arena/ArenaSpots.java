package dev.sirbepy.mc.minibosses.arena;

import dev.sirbepy.mc.minibosses.engine.FightArea;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;

import java.util.Optional;
import java.util.Set;

/** Finds somewhere safe to stand inside an arena, for putting a stranded fighter back. */
final class ArenaSpots {

    /** Candidates sit this many blocks in from the box edge, so nobody is returned onto the rim. */
    private static final int EDGE_INSET = 2;
    private static final int GRID_STEP = 2;
    /** Beyond this distance from the Guardian a spot is as good as any other; closer to the middle wins from there. */
    private static final double FAR_ENOUGH = 12.0;
    /** The ground beside a spot may differ this much in height before the spot counts as an edge. */
    private static final double MAX_STEP = 1.0;
    private static final double PLAYER_HEIGHT = 1.8;

    private static final Set<Material> HARMFUL_GROUND = Set.of(Material.MAGMA_BLOCK, Material.CACTUS,
            Material.CAMPFIRE, Material.SOUL_CAMPFIRE);
    private static final Set<Material> HARMFUL_AIR = Set.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE);

    private ArenaSpots() {
    }

    /**
     * The standable spot in {@code arena} farthest from {@code bossAt} (up to {@link #FAR_ENOUGH}), nearest
     * the middle among equals. A spot has solid ground under it and on all four sides at about the same
     * height (so never over a void or on an edge), two free blocks to stand in, and nothing harmful in them.
     * Falls back to the arena's own rise point, which has a floor by construction, when nothing else
     * qualifies; empty only when even that is not standable.
     */
    static Optional<Location> safeSpot(Arena arena, Location bossAt) {
        FightArea area = FightArea.of(arena);
        BoundingBox box = arena.box();
        Location middle = arena.center();
        double floorY = middle.getY();
        Location boss = bossAt != null && arena.contains(bossAt) ? bossAt : middle;

        Location best = null;
        double bestFar = -1;
        double bestMiddle = Double.MAX_VALUE;
        for (double x = box.getMinX() + EDGE_INSET + 0.5; x < box.getMaxX() - EDGE_INSET; x += GRID_STEP) {
            for (double z = box.getMinZ() + EDGE_INSET + 0.5; z < box.getMaxZ() - EDGE_INSET; z += GRID_STEP) {
                Location spot = standable(area, arena, Math.floor(x) + 0.5, Math.floor(z) + 0.5, floorY);
                if (spot == null) {
                    continue;
                }
                double far = Math.min(FAR_ENOUGH, horizontal(spot, boss));
                double toMiddle = horizontal(spot, middle);
                if (far > bestFar + 1.0e-9 || (Math.abs(far - bestFar) <= 1.0e-9 && toMiddle < bestMiddle)) {
                    best = spot;
                    bestFar = far;
                    bestMiddle = toMiddle;
                }
            }
        }
        if (best != null) {
            return Optional.of(best);
        }
        return standable(area, arena, middle.getX(), middle.getZ(), floorY) == null
                ? Optional.empty() : Optional.of(middle);
    }

    private static Location standable(FightArea area, Arena arena, double x, double z, double refY) {
        if (!area.hasGround(x, z, refY)) {
            return null;
        }
        double y = area.surfaceY(x, z, refY);
        for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            double nx = x + side[0];
            double nz = z + side[1];
            if (!area.hasGround(nx, nz, refY) || Math.abs(area.surfaceY(nx, nz, refY) - y) > MAX_STEP) {
                return null;
            }
        }
        World world = area.world();
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        Block feet = world.getBlockAt(bx, by, bz);
        Block head = world.getBlockAt(bx, by + 1, bz);
        Block ground = world.getBlockAt(bx, by - 1, bz);
        if (feet.getType().isSolid() || head.getType().isSolid() || HARMFUL_AIR.contains(feet.getType())
                || HARMFUL_AIR.contains(head.getType()) || HARMFUL_GROUND.contains(ground.getType())) {
            return null;
        }
        Location spot = new Location(world, x, y, z);
        // The head must still be inside the box, or the lock would refuse the player's own landing.
        return arena.contains(spot) && arena.contains(spot.clone().add(0, PLAYER_HEIGHT, 0)) ? spot : null;
    }

    private static double horizontal(Location a, Location b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }
}
