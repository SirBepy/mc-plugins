package dev.sirbepy.mc.claudebridge.config;

import dev.sirbepy.mc.core.Messages;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Loads and holds everything from config.yml. */
public final class ClaudeBridgeConfig {

    private static final String ALLOWED_PATH = "claude-allowed-uuids";

    private final JavaPlugin plugin;
    private volatile Set<UUID> claudeAllowed = Set.of();
    private volatile long cooldownSeconds;
    private volatile long onlineThresholdSeconds;
    private volatile Messages messages;

    public ClaudeBridgeConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();
        cooldownSeconds = config.getLong("cooldown-seconds", 20);
        onlineThresholdSeconds = config.getLong("shenron-online-threshold-seconds", 45);
        messages = new Messages(messagesWithJarFallback(config));
        claudeAllowed = loadClaudeAllowed(config);
    }

    /**
     * The {@code claude-allowed-uuids} list. Same jar fallback as the messages: a live config.yml
     * written before /claude existed has no such key, and "no key" must not mean "nobody" or
     * "everybody". A key that is present always wins, an empty list included (that locks /claude).
     */
    private Set<UUID> loadClaudeAllowed(FileConfiguration config) {
        List<String> raw;
        // contains(), not isList(): a key that is present but not a list (a bare string) must lock
        // /claude, never fall through to the jar's three UUIDs.
        if (config.contains(ALLOWED_PATH, true)) {
            raw = config.getStringList(ALLOWED_PATH);
        } else {
            raw = jarDefaults().getStringList(ALLOWED_PATH);
        }
        Set<UUID> parsed = new HashSet<>();
        for (String entry : raw) {
            try {
                parsed.add(UUID.fromString(entry.trim()));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning(ALLOWED_PATH + " has an entry that is not a UUID, ignored: " + entry);
            }
        }
        return Set.copyOf(parsed);
    }

    private static YamlConfiguration jarDefaults() {
        try (InputStream stream = ClaudeBridgeConfig.class.getResourceAsStream("/config.yml")) {
            if (stream != null) {
                return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            // A jar resource stream only throws on close(); nothing to recover.
        }
        return new YamlConfiguration();
    }

    /**
     * The {@code messages} section with every key it lacks filled in from the jar's own bundled
     * {@code config.yml}. {@code saveDefaultConfig()} never rewrites an existing
     * {@code plugins/ClaudeBridge/config.yml}, so a key a newer jar adds (live's file predates
     * {@code shenron-offline}) would otherwise render as {@code [missing message: ...]}; the file's
     * own values still win. Same approach as Market's {@code MarketConfig}.
     */
    private static ConfigurationSection messagesWithJarFallback(FileConfiguration config) {
        YamlConfiguration merged = new YamlConfiguration();
        try (InputStream stream = ClaudeBridgeConfig.class.getResourceAsStream("/config.yml")) {
            if (stream != null) {
                copyStrings(YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8))
                        .getConfigurationSection("messages"), merged);
            }
        } catch (IOException e) {
            // A jar resource stream only throws on close(); everything copied above is kept.
        }
        copyStrings(config.getConfigurationSection("messages"), merged);
        return merged;
    }

    private static void copyStrings(ConfigurationSection from, ConfigurationSection into) {
        if (from == null) {
            return;
        }
        for (String key : from.getKeys(true)) {
            if (from.isString(key)) {
                into.set(key, from.getString(key));
            }
        }
    }

    public long cooldownSeconds() {
        return cooldownSeconds;
    }

    public long onlineThresholdSeconds() {
        return onlineThresholdSeconds;
    }

    /** Whether this player may use {@code /claude}. Matched on UUID, never the name (names change). */
    public boolean isClaudeAllowed(UUID uuid) {
        return claudeAllowed.contains(uuid);
    }

    public Messages messages() {
        return messages;
    }
}
