package dev.sirbepy.mc.almanac.data;

import dev.sirbepy.mc.core.YamlFiles;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** One YAML file per player under {@code players/}, cached while loaded and replaced atomically on every save. */
public final class AlmanacStore {

    private final File directory;
    private final Logger log;
    private final Map<UUID, PlayerCollection> cache = new HashMap<>();

    public AlmanacStore(File directory, Logger log) {
        this.directory = directory;
        this.log = log;
    }

    public PlayerCollection get(UUID id) {
        return cache.computeIfAbsent(id, this::load);
    }

    private PlayerCollection load(UUID id) {
        PlayerCollection collection = new PlayerCollection(id);
        File file = file(id);
        if (!file.exists()) {
            return collection;
        }
        try {
            YamlConfiguration yaml = YamlFiles.load(file);
            ConfigurationSection pieces = yaml.getConfigurationSection("pieces");
            if (pieces != null) {
                for (String pieceId : pieces.getKeys(false)) {
                    collection.put(pieceId, pieces.getInt(pieceId));
                }
            }
            loadRewards(yaml, collection.rewards());
        } catch (IOException e) {
            // Keep the unreadable file for inspection: starting empty and saving would overwrite a collection
            // that might be recoverable by hand.
            File quarantine = new File(directory, id + ".yml.corrupt-" + System.currentTimeMillis());
            if (file.renameTo(quarantine)) {
                log.log(Level.SEVERE, "Unreadable collection for " + id + " moved to " + quarantine.getName(), e);
            } else {
                log.log(Level.SEVERE, "Unreadable collection for " + id + " could not be quarantined", e);
            }
        }
        return collection;
    }

    private static void loadRewards(YamlConfiguration yaml, RewardState rewards) {
        rewards.restore(new LinkedHashSet<>(yaml.getStringList("rewards.pending")),
                new LinkedHashSet<>(yaml.getStringList("rewards.delivered")));
        String goose = yaml.getString("goose.id");
        if (goose != null) {
            try {
                rewards.setGoose(UUID.fromString(goose), yaml.getLong("goose.claimed-at"));
            } catch (IllegalArgumentException ignored) {
                // A hand-edited bad id just means no goose is on record; the player can claim again.
            }
        }
        rewards.restoreEggs(yaml.getLong("eggs.day", -1), yaml.getInt("eggs.sold"));
    }

    public void save(UUID id) {
        PlayerCollection collection = cache.get(id);
        if (collection == null) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        collection.counts().forEach((pieceId, count) -> yaml.set("pieces." + pieceId, count));
        RewardState rewards = collection.rewards();
        yaml.set("rewards.pending", List.copyOf(rewards.pending()));
        yaml.set("rewards.delivered", List.copyOf(rewards.delivered()));
        if (rewards.gooseId() != null) {
            yaml.set("goose.id", rewards.gooseId().toString());
            yaml.set("goose.claimed-at", rewards.gooseClaimedAt());
        }
        if (rewards.eggDay() >= 0) {
            yaml.set("eggs.day", rewards.eggDay());
            yaml.set("eggs.sold", rewards.eggsSold());
        }
        try {
            YamlFiles.saveAtomically(yaml, file(id));
        } catch (IOException e) {
            log.log(Level.SEVERE, "Could not save the collection of " + id, e);
        }
    }

    /** Saves and drops the cached copy, so the next {@link #get} re-reads the file. */
    public void unload(UUID id) {
        save(id);
        cache.remove(id);
    }

    public void saveAll() {
        for (UUID id : Map.copyOf(cache).keySet()) {
            save(id);
        }
    }

    private File file(UUID id) {
        return new File(directory, id + ".yml");
    }
}
