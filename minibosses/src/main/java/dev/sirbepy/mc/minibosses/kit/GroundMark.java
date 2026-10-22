package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.Location;

/**
 * One warned circle on the ground, kept so the embers drawn over it while it warns stop the moment it
 * lands. The strike itself owns the warning and the hit; this only remembers where and whether.
 */
public final class GroundMark {

    private final Location spot;
    private boolean landed;

    public GroundMark(Location spot) {
        this.spot = spot;
    }

    public Location spot() {
        return spot;
    }

    public boolean landed() {
        return landed;
    }

    public void land() {
        landed = true;
    }
}
