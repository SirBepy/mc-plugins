package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.AlmanacService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Golden Geese: spawning one for a Keeper of the Flock, keeping it to one per player, and laying its eggs.
 * A goose is a real chicken tagged with its owner; only the goose the owner's file points at is allowed to
 * exist, so a reclaimed goose that was merely sitting in an unloaded chunk is removed when that chunk loads.
 */
public final class GooseKeeper {

    public enum Claim { NOT_ENTITLED, SPAWNED, RECLAIMED, ALIVE, COOLDOWN }

    /** {@code where} is set for ALIVE; {@code daysLeft} for COOLDOWN. */
    public record Outcome(Claim claim, Location where, long daysLeft) {
        static Outcome of(Claim claim) {
            return new Outcome(claim, null, 0);
        }
    }

    private static final long DAY_MILLIS = 86_400_000L;

    private final AlmanacService service;
    private final LongSupplier clock;
    private final Set<Chicken> geese = new HashSet<>();

    // Stops a goose or a laid egg from despawning; injectable because MockBukkit leaves both calls unimplemented.
    private final Consumer<Entity> keepLoaded;

    public GooseKeeper(AlmanacService service, LongSupplier clock) {
        this(service, clock, GooseKeeper::keepLoaded);
    }

    public GooseKeeper(AlmanacService service, LongSupplier clock, Consumer<Entity> keepLoaded) {
        this.service = service;
        this.clock = clock;
        this.keepLoaded = keepLoaded;
    }

    private static void keepLoaded(Entity entity) {
        if (entity instanceof Chicken goose) {
            goose.setRemoveWhenFarAway(false);
        } else if (entity instanceof Item egg) {
            // The owner may be offline for days; a five-minute despawn would eat the eggs.
            egg.setUnlimitedLifetime(true);
        }
    }

    /** The claim step for a Keeper of the Flock: a first goose, a reclaim, or a report on the live one. */
    public Outcome claim(Player player) {
        UUID id = player.getUniqueId();
        if (!service.hasSet(id, Reward.GOLDEN_GOOSE.setId())) {
            return Outcome.of(Claim.NOT_ENTITLED);
        }
        var state = service.collection(id).rewards();
        if (state.isPending(Reward.GOLDEN_GOOSE.id())) {
            Entity old = state.gooseId() == null ? null : Bukkit.getEntity(state.gooseId());
            if (old != null) {
                old.remove();
            }
            spawn(player);
            state.deliver(Reward.GOLDEN_GOOSE.id());
            service.store().save(id);
            return Outcome.of(Claim.SPAWNED);
        }
        Entity current = state.gooseId() == null ? null : Bukkit.getEntity(state.gooseId());
        if (current != null && current.isValid()) {
            return new Outcome(Claim.ALIVE, current.getLocation(), 0);
        }
        long sinceClaim = clock.getAsLong() - state.gooseClaimedAt();
        long reclaim = service.config().gooseReclaimMillis();
        if (sinceClaim < reclaim) {
            return new Outcome(Claim.COOLDOWN, null, (reclaim - sinceClaim + DAY_MILLIS - 1) / DAY_MILLIS);
        }
        spawn(player);
        service.store().save(id);
        return Outcome.of(Claim.RECLAIMED);
    }

    private void spawn(Player owner) {
        var config = service.config();
        long firstEgg = clock.getAsLong() + config.gooseLayIntervalMillis();
        Chicken goose = owner.getWorld().spawn(owner.getLocation(), Chicken.class, chicken -> {
            chicken.getPersistentDataContainer().set(RewardItems.GOLDEN_GOOSE, PersistentDataType.STRING, owner.getUniqueId().toString());
            chicken.getPersistentDataContainer().set(RewardItems.NEXT_EGG, PersistentDataType.LONG, firstEgg);
            var scale = chicken.getAttribute(Attribute.SCALE);
            if (scale != null) {
                scale.setBaseValue(config.gooseScale());
            }
            chicken.customName(Component.text(owner.getName() + "'s Golden Goose", NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            chicken.setCustomNameVisible(true);
            chicken.setInvulnerable(true);
            chicken.setPersistent(true);
            keepLoaded.accept(chicken);
            chicken.setAdult();
            chicken.setBreed(false);
            // Vanilla's lay timer would drop plain eggs; this value outlasts the server.
            chicken.setEggLayTime(Integer.MAX_VALUE);
        });
        service.collection(owner.getUniqueId()).rewards().setGoose(goose.getUniqueId(), clock.getAsLong());
        geese.add(goose);
    }

    /** Chunk loads: tracks geese the file still points at and removes any other copy of a goose. */
    public void onLoad(Collection<? extends Entity> entities) {
        for (Entity entity : entities) {
            if (!(entity instanceof Chicken chicken)) {
                continue;
            }
            UUID owner = RewardItems.ownerOf(chicken, RewardItems.GOLDEN_GOOSE);
            if (owner == null) {
                continue;
            }
            if (chicken.getUniqueId().equals(service.collection(owner).rewards().gooseId())) {
                geese.add(chicken);
            } else {
                chicken.remove();
            }
        }
    }

    public void onUnload(Collection<? extends Entity> entities) {
        geese.removeIf(goose -> entities.contains(goose));
    }

    /** Lays due eggs and sparkles; run every few seconds. Only loaded geese lay. */
    public void tick() {
        long now = clock.getAsLong();
        geese.removeIf(goose -> !goose.isValid());
        for (Chicken goose : geese) {
            Location at = goose.getLocation();
            goose.getWorld().spawnParticle(Particle.WAX_ON, at.clone().add(0, goose.getHeight() * 0.6, 0), 4, 0.25, 0.25, 0.25, 0);
            Long due = goose.getPersistentDataContainer().get(RewardItems.NEXT_EGG, PersistentDataType.LONG);
            if (due == null || now < due) {
                continue;
            }
            Item egg = goose.getWorld().dropItemNaturally(at, RewardItems.goldenEgg(1));
            keepLoaded.accept(egg);
            goose.getWorld().playSound(at, Sound.ENTITY_CHICKEN_EGG, 1f, 0.6f);
            goose.getPersistentDataContainer().set(RewardItems.NEXT_EGG, PersistentDataType.LONG,
                    now + service.config().gooseLayIntervalMillis());
        }
    }

    public int tracked() {
        return geese.size();
    }
}
