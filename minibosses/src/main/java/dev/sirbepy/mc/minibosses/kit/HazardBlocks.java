package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.Material;

import java.util.EnumSet;
import java.util.Set;

/** The blocks nobody should be put in or on by a Guardian mechanic: Void Step and /backtoarena share this one list. */
public final class HazardBlocks {

    /**
     * What a body must not stand in, on or be carried through. One set serves both the floor and the two
     * blocks of body room: a block that hurts underfoot (magma, a campfire) is no better a thing to share
     * space with, so a single list cannot disagree with itself about which spots are safe.
     */
    public static final Set<Material> UNSAFE = EnumSet.of(Material.FIRE, Material.SOUL_FIRE, Material.LAVA, Material.WATER,
            Material.BUBBLE_COLUMN, Material.COBWEB, Material.POWDER_SNOW, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.CACTUS, Material.MAGMA_BLOCK, Material.CAMPFIRE, Material.SOUL_CAMPFIRE);

    private HazardBlocks() {
    }
}
