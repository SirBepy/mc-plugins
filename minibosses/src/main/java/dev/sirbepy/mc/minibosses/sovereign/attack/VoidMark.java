package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.BossAttack;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.engine.Shape;
import dev.sirbepy.mc.minibosses.engine.Telegraph;
import dev.sirbepy.mc.minibosses.engine.TelegraphedStrike;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.kit.Runs;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.rig.RigMath;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Sovereign thrusts an arm out and flings an orb of void at the fighters, marking each (a capped
 * few when there are many) with a violet glyph that follows them across the floor. When the glyph has
 * followed long enough the circle under it locks where the fighter stands and brightens for a last
 * beat, then detonates: whoever is inside it is hurt and slowed. The circle is fixed from the moment it
 * locks, so the glyph is a threat only to someone who stays put; leaving the circle in the final beat
 * avoids it, and nothing outside the circle is ever hurt.
 *
 * <p>Heroic and Mythic also throw a chained mark: when a mark detonates, the nearest other fighter is
 * marked in turn, with a short follow, up to {@link SovereignTuning#chainCap}. Heroic adds Weakness to
 * the slow. Mythic's slow is deeper and each detonation leaves a short-lived void pocket
 * ({@link VoidPatches}) that hurts whoever lingers in it.
 *
 * <p>The attack holds the body still for its whole length. Nothing is placed in the world: the glyph,
 * the orb's flight and the detonation are particles.
 */
public final class VoidMark implements BossAttack {

    public static final String ID = "void_mark";

    private static final Color GLYPH_COLOR = Color.fromRGB(150, 60, 220);
    private static final Color LOCK_COLOR = Color.fromRGB(215, 90, 255);
    private static final double OUTLINE_SPACING = 0.8;
    /** Ticks between redraws of a glyph while it follows. */
    private static final int GLYPH_EVERY_TICKS = 2;
    /** Blocks above the fighter's feet the glyph's rising motes start. */
    private static final double GLYPH_HEIGHT = 2.4;
    /** Blocks between the motes of the orb's flight. */
    private static final double FLIGHT_SPACING = 0.9;
    private static final int ORB_MOTE_EVERY_TICKS = 3;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public RunningAttack start(FightContext ctx) {
        return Runs.held(ctx, this::begin);
    }

    /** The mark without its body hold, for {@link MarkCollapseCombo}, which holds the body through the whole chain. */
    RunningAttack begin(FightContext ctx) {
        float yaw = AttackKit.faceNearestFighter(ctx);
        ctx.animator().play("mark_windup", SovereignTuning.MARK_WINDUP_TICKS);
        ctx.effects().sound(ctx.boss().getLocation(), Sound.ENTITY_ENDERMAN_SCREAM, 2.0f, 0.5f);

        RunningAttack windup = Runs.withTick(Runs.pause(SovereignTuning.MARK_WINDUP_TICKS), age -> orbGlow(ctx, yaw, age));
        RunningAttack cast = Runs.then(windup, () -> cast(ctx, yaw));
        // Held every tick: nothing else may turn the body while the arm is out.
        return Runs.withTick(cast, age -> AttackKit.face(ctx, yaw));
    }

    private RunningAttack cast(FightContext ctx, float yaw) {
        Location orb = orb(ctx, yaw, "mark_hit");
        ctx.animator().play("mark_hit", SovereignTuning.MARK_HIT_POSE_TICKS);
        ctx.effects().sound(orb, Sound.ENTITY_ENDER_EYE_LAUNCH, 2.0f, 0.5f);

        Cast cast = new Cast(ctx, orb);
        List<Player> targets = AttackKit.shuffledFighters(ctx);
        int marked = Math.min(targets.size(), SovereignTuning.markCap(ctx.tier()));
        for (int i = 0; i < marked; i++) {
            cast.mark(targets.get(i), SovereignTuning.markFollowTicks(ctx.tier()), false);
        }
        return Runs.recover(cast, SovereignTuning.MARK_RECOVERY_TICKS);
    }

    /** Where the orb is in {@code pose}, from the model's own anchor; in front of the boss without a model. */
    private Location orb(FightContext ctx, float yaw, String pose) {
        Location feet = AttackKit.feet(ctx);
        feet.setYaw(yaw);
        return AttackKit.anchorOr(ctx, pose, "orb_r", feet, 1.5 * RigMath.tierSize(ctx.tier()), 2.5);
    }

    /** Motes off the orb while the arm is thrust out. */
    private void orbGlow(FightContext ctx, float yaw, int age) {
        if (age % ORB_MOTE_EVERY_TICKS != 0) {
            return;
        }
        Location orb = orb(ctx, yaw, "mark_windup");
        if (ctx.area().contains(orb)) {
            ctx.effects().particle(orb.getWorld(), Particle.PORTAL, orb.getX(), orb.getY(), orb.getZ(), 6, 0.25);
        }
    }

    /** The marks of one cast, followed and detonated tick by tick; finishes when none is left. */
    private static final class Cast implements RunningAttack {

        private final FightContext ctx;
        private final Location orb;
        private final List<Mark> marks = new ArrayList<>();
        /** Fighters already hurt by the first marks, and by the chained ones: one hurt per wave however many circles overlap. */
        private final Set<UUID> hitByMarks = new HashSet<>();
        private final Set<UUID> hitByChains = new HashSet<>();
        private int chainsLeft;

        private Cast(FightContext ctx, Location orb) {
            this.ctx = ctx;
            this.orb = orb;
            this.chainsLeft = SovereignTuning.chainCap(ctx.tier());
        }

        private void mark(Player target, int followTicks, boolean chained) {
            Mark mark = new Mark(target, followTicks, chained);
            marks.add(mark);
            flight(target.getLocation());
            mark.glyph();
        }

        @Override
        public boolean tick() {
            // Only the marks there are now: a detonation appends the mark it chains to, which starts following next tick.
            int count = marks.size();
            for (int i = 0; i < count; i++) {
                marks.get(i).tick();
            }
            marks.removeIf(mark -> mark.done);
            return marks.isEmpty();
        }

        @Override
        public void cancel() {
            marks.forEach(Mark::cancel);
            marks.clear();
        }

        /** The orb's flight: motes along an arc from the hand to {@code to}. */
        private void flight(Location to) {
            double length = orb.distance(to);
            int steps = Math.max(1, (int) Math.ceil(length / FLIGHT_SPACING));
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                double x = orb.getX() + (to.getX() - orb.getX()) * t;
                double y = orb.getY() + (to.getY() - orb.getY()) * t + Math.sin(Math.PI * t) * SovereignTuning.ORB_ARC;
                double z = orb.getZ() + (to.getZ() - orb.getZ()) * t;
                if (ctx.area().contains(new Location(to.getWorld(), x, y, z))) {
                    ctx.effects().particle(to.getWorld(), Particle.PORTAL, x, y, z, 2, 0.12);
                }
            }
        }

        private void detonate(Mark mark, Location spot, List<Player> caught) {
            Tier tier = ctx.tier();
            ctx.effects().sound(spot, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.6f);
            ctx.effects().sound(spot, Sound.BLOCK_END_PORTAL_SPAWN, 0.8f, 1.6f);
            if (ctx.area().contains(spot)) {
                ctx.effects().particle(spot.getWorld(), Particle.PORTAL, spot.getX(), spot.getY() + 0.8, spot.getZ(), 40,
                        SovereignTuning.MARK_RADIUS * 0.5);
                ctx.effects().particle(spot.getWorld(), Particle.REVERSE_PORTAL, spot.getX(), spot.getY() + 0.5, spot.getZ(),
                        20, SovereignTuning.MARK_RADIUS * 0.4);
            }
            Set<UUID> alreadyHit = mark.chained ? hitByChains : hitByMarks;
            double multiple = mark.chained ? SovereignTuning.CHAIN_DAMAGE_MULTIPLE : SovereignTuning.MARK_DAMAGE_MULTIPLE;
            for (Player player : caught) {
                if (!alreadyHit.add(player.getUniqueId())) {
                    continue; // one fighter in two overlapping circles is hurt once
                }
                ctx.damage(player, SovereignKit.baseDamage(ctx) * multiple);
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, SovereignTuning.MARK_SLOW_TICKS,
                        SovereignTuning.markSlowAmplifier(tier), false, true, true));
                if (SovereignTuning.markWeakTicks(tier) > 0) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, SovereignTuning.markWeakTicks(tier), 0,
                            false, true, true));
                }
            }
            if (SovereignTuning.hasPockets(tier)) {
                VoidPatches.of(ctx).openPocket(spot);
            }
            if (!mark.chained && chainsLeft > 0) {
                chain(mark.target, spot);
            }
        }

        /** Marks the nearest fighter other than {@code from}, if there is one. */
        private void chain(Player from, Location spot) {
            ctx.fighters().stream().filter(p -> !p.getUniqueId().equals(from.getUniqueId()))
                    .min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(spot)))
                    .ifPresent(next -> {
                        chainsLeft--;
                        mark(next, SovereignTuning.CHAIN_FOLLOW_TICKS, true);
                    });
        }

        /** One fighter's mark: following them, then locked as a warned circle, then gone. */
        private final class Mark {
            private final Player target;
            private final int followTicks;
            private final boolean chained;
            private int followed;
            private TelegraphedStrike strike;
            private boolean done;

            private Mark(Player target, int followTicks, boolean chained) {
                this.target = target;
                this.followTicks = followTicks;
                this.chained = chained;
            }

            private void tick() {
                if (done) {
                    return;
                }
                if (strike != null) {
                    done = strike.tick();
                    return;
                }
                if (!ctx.isEligible(target)) {
                    done = true; // gone from the fight: nothing is left to mark
                    return;
                }
                followed++;
                if (followed >= followTicks) {
                    lock();
                } else if (followed % GLYPH_EVERY_TICKS == 0) {
                    glyph();
                }
            }

            /** Fixes the circle where the fighter stands now and warns it for the final beat. */
            private void lock() {
                Location spot = AttackKit.groundUnder(ctx, target.getLocation());
                strike = TelegraphedStrike.start(ctx,
                        Telegraph.of(new Shape.Circle(spot, SovereignTuning.MARK_RADIUS), SovereignTuning.markLockTicks(ctx.tier()))
                                .withColor(LOCK_COLOR).withSounds(Sound.BLOCK_END_PORTAL_FRAME_FILL, null),
                        caught -> detonate(this, spot, caught));
            }

            /** The glyph under the fighter: a ring in the circle's size and motes rising off their head. */
            private void glyph() {
                Location at = AttackKit.groundUnder(ctx, target.getLocation());
                for (Vector point : new Shape.Circle(at, SovereignTuning.MARK_RADIUS).outline(OUTLINE_SPACING)) {
                    Location dot = new Location(at.getWorld(), point.getX(), point.getY(), point.getZ());
                    if (ctx.area().contains(dot)) {
                        ctx.effects().dust(dot.getWorld(), dot.getX(), dot.getY() + 0.15, dot.getZ(), GLYPH_COLOR, 1.0f);
                    }
                }
                Location head = target.getLocation().add(0, GLYPH_HEIGHT, 0);
                if (ctx.area().contains(head)) {
                    ctx.effects().particle(head.getWorld(), Particle.REVERSE_PORTAL, head.getX(), head.getY(), head.getZ(), 4, 0.25);
                }
            }

            private void cancel() {
                done = true;
                if (strike != null) {
                    strike.cancel();
                }
            }
        }
    }
}
