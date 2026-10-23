package dev.sirbepy.mc.minibosses.engine;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** The persistent-data keys the engine reads and writes, built in one place so they cannot drift apart. */
public final class EngineKeys {

    private EngineKeys() {
    }

    /** The namespace of every key the plugin builds from itself, for code that has no plugin instance to hand. */
    private static final String NAMESPACE = "minibosses";

    /** On a Guardian boss: its Guardian id (STRING). */
    public static NamespacedKey guardian(Plugin plugin) {
        return new NamespacedKey(plugin, "guardian");
    }

    /** {@link #guardian(Plugin)} for static helpers that never see the plugin; the same key. */
    public static NamespacedKey guardian() {
        return new NamespacedKey(NAMESPACE, "guardian");
    }

    /** On a Guardian boss: the tier it was summoned at, a {@code Tier} name (STRING). */
    public static NamespacedKey guardianTier(Plugin plugin) {
        return new NamespacedKey(plugin, "guardian_tier");
    }

    /** On a boss: the index of the last phase whose transition hook fired (INTEGER). */
    public static NamespacedKey phase(Plugin plugin) {
        return new NamespacedKey(plugin, "boss_phase");
    }

    /** On a Guardian boss: where it rose, as {@code x,y,z} (STRING). */
    public static NamespacedKey spawnCenter(Plugin plugin) {
        return new NamespacedKey(plugin, "spawn_center");
    }

    /** On a temporary fight entity: the UUID of the boss that owns it (STRING). */
    public static NamespacedKey owner(Plugin plugin) {
        return new NamespacedKey(plugin, "fight_owner");
    }
}
