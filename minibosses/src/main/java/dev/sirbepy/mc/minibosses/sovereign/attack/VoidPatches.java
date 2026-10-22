package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightTicker;
import dev.sirbepy.mc.minibosses.engine.Shape;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * Ground the Sovereign's attacks leave behind for a few seconds: the void pockets of a Mythic Void Mark,
 * which hurt whoever stands in them, and the pits of a collapsed rift or a closed Gravity Well, which are only drawn. They belong
 * to the fight, not to the attack that made them, so they live in a {@link FightTicker} that keeps
 * running between attacks and is closed when the fight ends. A patch is drawn for its whole life (never
 * invisible damage), expires on its own, and at most {@link SovereignTuning#PATCH_MAX} exist at once: a
 * newer patch pushes out the oldest.
 */
final class VoidPatches implements FightTicker {

    private static final Color PIT_COLOR = Color.fromRGB(70, 20, 120);
    private static final Color POCKET_COLOR = Color.fromRGB(150, 60, 220);
    private static final double OUTLINE_SPACING = 0.8;
    /** Lifts particles off the floor so they are not buried in the surface block. */
    private static final double LIFT = 0.15;

    /** {@code damageMultiple} 0 is a pit that is only drawn; above 0 it hurts every {@code POCKET_HIT_EVERY_TICKS}. */
    private record Patch(Location at, double radius, long expiresAt, double damageMultiple, long openedAt) {
    }

    private final FightContext ctx;
    private final List<Patch> patches = new ArrayList<>();
    private long now;

    private VoidPatches(FightContext ctx) {
        this.ctx = ctx;
    }

    /** The patches of this fight, started (and ticking) on first use. */
    static VoidPatches of(FightContext ctx) {
        return ctx.state(VoidPatches.class, c -> {
            VoidPatches created = new VoidPatches(c);
            c.addTicker(created);
            return created;
        });
    }

    /** How many are alive now. */
    int count() {
        return patches.size();
    }

    /** A hurting pocket of the void at {@code at}, for {@link SovereignTuning#POCKET_LIFE_TICKS}. */
    void openPocket(Location at) {
        add(new Patch(at, SovereignTuning.POCKET_RADIUS, now + SovereignTuning.POCKET_LIFE_TICKS,
                SovereignTuning.POCKET_DAMAGE_MULTIPLE, now));
    }

    /** A collapsed rift's pit at {@code at}: drawn for {@link SovereignTuning#RIFT_PIT_TICKS}, harmless. */
    void openPit(Location at, double radius) {
        openPit(at, radius, SovereignTuning.RIFT_PIT_TICKS);
    }

    /** A harmless pit drawn for {@code lifeTicks}: what a closed Gravity Well leaves. */
    void openPit(Location at, double radius, int lifeTicks) {
        add(new Patch(at, radius, now + lifeTicks, 0.0, now));
    }

    private void add(Patch patch) {
        patches.add(patch);
        while (patches.size() > SovereignTuning.PATCH_MAX) {
            patches.remove(0);
        }
    }

    @Override
    public boolean tick() {
        now++;
        patches.removeIf(patch -> patch.expiresAt() <= now);
        if (patches.isEmpty()) {
            return false; // kept: the next attack of this fight reuses it
        }
        if (now % SovereignTuning.PATCH_DRAW_EVERY_TICKS == 0) {
            patches.forEach(this::draw);
        }
        for (Patch patch : patches) {
            long age = now - patch.openedAt();
            if (patch.damageMultiple() > 0 && age > 0 && age % SovereignTuning.POCKET_HIT_EVERY_TICKS == 0) {
                burn(patch);
            }
        }
        return false;
    }

    @Override
    public void close() {
        patches.clear();
    }

    private void burn(Patch patch) {
        Shape.Circle circle = new Shape.Circle(patch.at(), patch.radius());
        for (Player player : ctx.fighters()) {
            if (circle.contains(player.getLocation())) {
                ctx.damage(player, SovereignKit.baseDamage(ctx) * patch.damageMultiple());
            }
        }
    }

    private void draw(Patch patch) {
        Location centre = patch.at();
        boolean pocket = patch.damageMultiple() > 0;
        Color color = pocket ? POCKET_COLOR : PIT_COLOR;
        for (Vector point : new Shape.Circle(centre, patch.radius()).outline(OUTLINE_SPACING)) {
            Location at = new Location(ctx.area().world(), point.getX(), point.getY(), point.getZ());
            if (ctx.area().contains(at)) {
                ctx.effects().dust(at.getWorld(), at.getX(), at.getY() + LIFT, at.getZ(), color, 1.0f);
            }
        }
        if (ctx.area().contains(centre)) {
            // A pit swirls inward, a pocket drifts upward.
            Particle swirl = pocket ? Particle.PORTAL : Particle.REVERSE_PORTAL;
            ctx.effects().particle(centre.getWorld(), swirl, centre.getX(), centre.getY() + 0.6, centre.getZ(), 6,
                    patch.radius() * 0.5);
        }
    }
}
