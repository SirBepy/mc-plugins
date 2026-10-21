package dev.sirbepy.mc.almanac.trade;

import dev.sirbepy.mc.core.YamlFiles;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * When each pair of players last finished a trade, saved in {@code trades.yml} so the wait survives a
 * restart and a relog. The key is the two UUIDs in sorted order, so A-B and B-A are the same pair and A-C
 * is a different one.
 */
public final class TradeLedger {

    private final File file;
    private final Logger log;
    private final Map<String, Long> lastTrade = new HashMap<>();

    public TradeLedger(File file, Logger log) {
        this.file = file;
        this.log = log;
        load();
    }

    public static String key(UUID a, UUID b) {
        String first = a.toString();
        String second = b.toString();
        return first.compareTo(second) <= 0 ? first + "_" + second : second + "_" + first;
    }

    /** Milliseconds until the pair may trade again; zero or less when they can. */
    public long remaining(UUID a, UUID b, long now, long cooldownMillis) {
        Long last = lastTrade.get(key(a, b));
        return last == null ? 0 : cooldownMillis - (now - last);
    }

    /**
     * Starts the pair's wait and writes the file. Expired pairs are dropped on the way, so the file only ever
     * holds the waits still running. Returns false if the file could not be written (the wait still holds
     * until the next restart).
     */
    public boolean record(UUID a, UUID b, long now, long cooldownMillis) {
        lastTrade.put(key(a, b), now);
        lastTrade.values().removeIf(last -> now - last >= cooldownMillis);
        YamlConfiguration yaml = new YamlConfiguration();
        lastTrade.forEach((pair, last) -> yaml.set("pairs." + pair, last));
        try {
            YamlFiles.saveAtomically(yaml, file);
            return true;
        } catch (IOException e) {
            log.log(Level.SEVERE, "Could not save " + file.getName() + "; this pair's trade wait is lost on restart", e);
            return false;
        }
    }

    private void load() {
        try {
            ConfigurationSection pairs = YamlFiles.load(file).getConfigurationSection("pairs");
            if (pairs != null) {
                for (String pair : pairs.getKeys(false)) {
                    lastTrade.put(pair, pairs.getLong(pair));
                }
            }
        } catch (IOException e) {
            // Keep the unreadable file for inspection: saving over it would destroy waits that could be recovered by hand.
            File quarantine = new File(file.getParentFile(), file.getName() + ".corrupt-" + System.currentTimeMillis());
            log.log(Level.SEVERE, "Unreadable " + file.getName()
                    + (file.renameTo(quarantine) ? " moved to " + quarantine.getName() : " could not be moved aside"), e);
        }
    }
}
