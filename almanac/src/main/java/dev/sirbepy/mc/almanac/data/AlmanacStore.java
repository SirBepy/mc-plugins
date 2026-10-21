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
        rewards.restoreBlessings(new LinkedHashSet<>(yaml.getStringList("prestige.blessings")));
        rewards.setEquippedTitle(yaml.getString("prestige.title"));
        rewards.setEquippedAura(yaml.getString("prestige.aura"));
        String petSkin = yaml.getString("prestige.pet-skin.variant");
        if (petSkin != null) {
            UUID pet = null;
            try {
                pet = UUID.fromString(yaml.getString("prestige.pet-skin.pet", ""));
            } catch (IllegalArgumentException ignored) {
                // The pick stays spent even if the pet id was lost; only the record of which pet is gone.
            }
            rewards.restorePetSkin(petSkin, pet);
        }
    }

    /** False when the file could not be written, so a caller that must not lose a change can roll it back. */
    public boolean save(UUID id) {
        PlayerCollection collection = cache.get(id);
        if (collection == null) {
            return true;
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
        yaml.set("prestige.blessings", List.copyOf(rewards.blessings()));
        yaml.set("prestige.title", rewards.equippedTitle());
        yaml.set("prestige.aura", rewards.equippedAura());
        if (rewards.petSkinUsed()) {
            yaml.set("prestige.pet-skin.variant", rewards.petSkin());
            yaml.set("prestige.pet-skin.pet", rewards.petSkinPet() == null ? null : rewards.petSkinPet().toString());
        }
        try {
            YamlFiles.saveAtomically(yaml, file(id));
            return true;
        } catch (IOException e) {
            log.log(Level.SEVERE, "Could not save the collection of " + id, e);
            return false;
        }
    }

    /** True while the collection is cached, i.e. the player is online or an admin command has not released it. */
    public boolean isLoaded(UUID id) {
        return cache.containsKey(id);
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
