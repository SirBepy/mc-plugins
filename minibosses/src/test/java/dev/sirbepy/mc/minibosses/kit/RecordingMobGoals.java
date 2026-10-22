package dev.sirbepy.mc.minibosses.kit;

import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.MobGoals;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Stands in for Paper's {@link MobGoals}, which MockBukkit does not have, and records which vanilla goals
 * a Guardian removed from which mob. Every other call is a no-op returning the type's empty value.
 */
public final class RecordingMobGoals {

    public record Removal(UUID mob, GoalKey<?> key) {
    }

    public final List<Removal> removed = new ArrayList<>();

    public MobGoals goals() {
        return (MobGoals) Proxy.newProxyInstance(MobGoals.class.getClassLoader(), new Class<?>[] {MobGoals.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("removeGoal") && args[1] instanceof GoalKey<?> key) {
                        removed.add(new Removal(((org.bukkit.entity.Mob) args[0]).getUniqueId(), key));
                    }
                    return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
    }

    /** True if the goal {@code key} was removed from the mob {@code mob}. */
    public boolean removedFrom(UUID mob, GoalKey<?> key) {
        return removed.stream().anyMatch(r -> r.mob().equals(mob) && r.key().equals(key));
    }
}
