package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.FightTicker;
import dev.sirbepy.mc.minibosses.engine.Shape;
import dev.sirbepy.mc.minibosses.engine.Telegraph;
import dev.sirbepy.mc.minibosses.engine.TelegraphedStrike;
import dev.sirbepy.mc.minibosses.kit.AttackKit;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigDouble;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The False Sovereigns of one fight: copies of the boss's cube-built body, each on an invisible carrier
 * mob of its own (a {@link RigDouble}), raised by {@link FalseSovereigns} and outliving the cast. At most
 * {@link SovereignTuning#decoyCap} are alive at once.
 *
 * <p>A decoy is a prop with a threat attached. One hit from a fighter dispels it ({@link #dispel}): a
 * small burst, no damage to the boss, no loot, no experience, and the decoy is not a fighter. One left
 * standing for {@link SovereignTuning#DECOY_LIFE_TICKS} warns a small pulse circle where it stands for
 * {@link SovereignTuning#DECOY_PULSE_WARN_TICKS} ticks, then pulses once and vanishes; hitting it during
 * that warning cancels the pulse. Nothing here hurts without the circle having been drawn first.
 *
 * <p>The decoys belong to the fight, not to the cast, so they live in a {@link FightTicker}: it ends them
 * when nobody is left in the area and when the fight ends, and drops one whose carrier was removed from
 * outside (a command, an unloaded chunk). Carrier and part displays are fight entities, so the engine's
 * own cleanup and stray sweep remove them too.
 */
public final class SovereignDecoys implements FightTicker {

    private static final Color PULSE_COLOR = Color.fromRGB(150, 70, 230);

    private static final class Decoy {
        private final RigDouble body;
        private final long expiresAt;
        private TelegraphedStrike pulse;

        private Decoy(RigDouble body, long expiresAt) {
            this.body = body;
            this.expiresAt = expiresAt;
        }
    }

    private final FightContext ctx;
    private final List<Decoy> decoys = new ArrayList<>();
    private long now;

    private SovereignDecoys(FightContext ctx) {
        this.ctx = ctx;
    }

    /** The decoys of this fight, started (and ticking) on first use. */
    public static SovereignDecoys of(FightContext ctx) {
        return ctx.state(SovereignDecoys.class, c -> {
            SovereignDecoys created = new SovereignDecoys(c);
            c.addTicker(created);
            return created;
        });
    }

    /** True for the carrier mob of a decoy: what the Sovereign's listener keeps from being an ordinary Enderman. */
    public static boolean isDecoy(Entity entity) {
        return entity.getScoreboardTags().contains(RigDouble.TAG);
    }

    /** How many are alive now; one removed from outside or killed no longer counts. */
    public int live() {
        prune();
        return decoys.size();
    }

    /** How many more may be raised before the cap. */
    public int room() {
        return Math.max(0, SovereignTuning.decoyCap(ctx.tier()) - live());
    }

    public List<LivingEntity> carriers() {
        prune();
        return decoys.stream().map(decoy -> decoy.body.carrier()).toList();
    }

    /**
     * Raises a decoy at {@code at}, facing its yaw, with the body of the boss in the folded-arms pose; empty
     * when the cap is reached or the boss has no model to copy.
     */
    public Optional<LivingEntity> spawn(Location at) {
        Optional<RigBody> boss = AttackKit.body(ctx);
        if (boss.isEmpty() || room() == 0) {
            return Optional.empty();
        }
        RigDouble body = RigDouble.spawn(boss.get().rig().definition(), ctx, at, SovereignTuning.DECOY_HEALTH);
        body.rig().play("decoy", SovereignTuning.DECOY_POSE_TICKS);
        decoys.add(new Decoy(body, now + SovereignTuning.DECOY_LIFE_TICKS));
        return Optional.of(body.carrier());
    }

    /**
     * A fighter's hit on {@code carrier}: the decoy goes in a small burst and any pulse it had warned is
     * cancelled. False for an entity that is not one of this fight's decoys.
     */
    public boolean dispel(Entity carrier) {
        for (Decoy decoy : decoys) {
            if (decoy.body.carrier().equals(carrier)) {
                Location at = carrier.getLocation();
                ctx.effects().particle(at.getWorld(), Particle.POOF, at.getX(), at.getY() + 1.5, at.getZ(), 14, 0.5);
                ctx.effects().particle(at.getWorld(), Particle.END_ROD, at.getX(), at.getY() + 1.5, at.getZ(), 8, 0.6);
                ctx.effects().sound(at, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.2f, 0.7f);
                remove(decoy);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean tick() {
        now++;
        prune();
        if (decoys.isEmpty()) {
            return false; // kept: the next cast of this fight reuses it
        }
        if (ctx.fighters().isEmpty()) {
            new ArrayList<>(decoys).forEach(this::remove);
            return false;
        }
        for (Decoy decoy : new ArrayList<>(decoys)) {
            decoy.body.tick();
            if (decoy.pulse != null) {
                if (decoy.pulse.tick()) {
                    remove(decoy); // pulsed: it has done what it was for
                }
            } else if (now >= decoy.expiresAt) {
                warnPulse(decoy);
            }
        }
        return false;
    }

    @Override
    public void close() {
        new ArrayList<>(decoys).forEach(this::remove);
    }

    /** The decoy's time is up: it marks a small circle under itself, and pulses when the warning is over. */
    private void warnPulse(Decoy decoy) {
        Location at = decoy.body.carrier().getLocation();
        double damage = SovereignKit.baseDamage(ctx) * SovereignTuning.DECOY_PULSE_DAMAGE_MULTIPLE;
        ctx.effects().sound(at, Sound.ENTITY_ENDERMAN_STARE, 1.0f, 0.8f);
        decoy.pulse = TelegraphedStrike.start(ctx,
                Telegraph.of(new Shape.Circle(at, SovereignTuning.DECOY_PULSE_RADIUS), SovereignTuning.DECOY_PULSE_WARN_TICKS)
                        .withColor(PULSE_COLOR).withSounds(null, Sound.ENTITY_GENERIC_EXPLODE),
                hit -> {
                    ctx.effects().particle(at.getWorld(), Particle.REVERSE_PORTAL, at.getX(), at.getY() + 0.6, at.getZ(), 30,
                            SovereignTuning.DECOY_PULSE_RADIUS * 0.5);
                    hit.forEach(player -> ctx.damage(player, damage));
                });
    }

    private void remove(Decoy decoy) {
        if (decoy.pulse != null) {
            decoy.pulse.cancel();
        }
        decoy.body.dispose();
        decoys.remove(decoy);
    }

    /** Forgets decoys that died or were removed from outside, so they stop counting against the cap. */
    private void prune() {
        for (Decoy decoy : new ArrayList<>(decoys)) {
            if (!decoy.body.valid()) {
                remove(decoy);
            }
        }
    }
}
