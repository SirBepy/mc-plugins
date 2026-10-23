package dev.sirbepy.mc.minibosses.engine;

import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;

import java.util.Optional;

/**
 * Spawns one Guardian at a tier; each Guardian's own fight class provides it. Empty when the Guardian's
 * definition failed to load, so callers can refuse without spending anything. Shared by the real summon
 * flow and the ops rehearsal command, neither of which should depend on the other.
 */
@FunctionalInterface
public interface GuardianSpawner {
    Optional<LivingEntity> spawn(Location at, Tier tier);
}
