package dev.sirbepy.mc.minibosses.kit;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Marks a teleport as the fight's own, for a boss whose vanilla AI also teleports (an Enderman).
 * The Guardian's listener cancels every {@code EntityTeleportEvent} of its boss except one raised while
 * {@link #run} is on the stack, so a scripted blink is the only way the boss ever moves by teleport.
 *
 * <p>The marker is a persistent-data flag set and cleared around the call, so it needs no per-fight
 * registry and is never left behind: the event fires synchronously inside the teleport.
 */
public final class ScriptedTeleport {

    private ScriptedTeleport() {
    }

    private static NamespacedKey key(Plugin plugin) {
        return new NamespacedKey(plugin, "scripted_teleport");
    }

    /** Runs {@code teleport} with {@code entity} marked as teleporting on the fight's own orders. */
    public static void run(Plugin plugin, Entity entity, Runnable teleport) {
        entity.getPersistentDataContainer().set(key(plugin), PersistentDataType.BOOLEAN, true);
        try {
            teleport.run();
        } finally {
            entity.getPersistentDataContainer().remove(key(plugin));
        }
    }

    /** True while {@link #run} is teleporting {@code entity}. */
    public static boolean is(Plugin plugin, Entity entity) {
        return entity.getPersistentDataContainer().has(key(plugin), PersistentDataType.BOOLEAN);
    }
}
