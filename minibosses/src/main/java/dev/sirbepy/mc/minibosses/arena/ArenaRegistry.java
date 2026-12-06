package dev.sirbepy.mc.minibosses.arena;

import dev.sirbepy.mc.core.YamlFiles;
import dev.sirbepy.mc.minibosses.registry.GuardianDef;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.BoundingBox;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Each Guardian's arena, the box ImMijo built for it, in {@code arenas.yml}, set by an op with
 * {@code /guardianadmin arena set}. Once a Guardian has an arena it can only be summoned inside it.
 * Before that, an Overworld Guardian can be summoned anywhere and a Nether or End one not at all
 * (Joe, 2026-10-21: only the Sentinel is fightable until the other arenas are built).
 */
public final class ArenaRegistry {

    /** Where a summon attempt stands. */
    public enum Rule {
        /** No arena yet, and this Guardian may be summoned anywhere meanwhile. */
        ANYWHERE,
        /** Inside this Guardian's arena. */
        IN_ARENA,
        /** This Guardian has an arena and the player is not in it. */
        WRONG_PLACE,
        /** No arena yet, and this Guardian waits for one. */
        NOT_READY
    }

    private final File file;
    private final Logger logger;
    private final GuardianRegistry guardians;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    /**
     * Sections {@link #load} could not turn into an arena (their world isn't loaded right now), kept
     * as written so the next {@link #save} doesn't erase another world's registration.
     */
    private final Map<String, Map<String, Object>> unresolved = new LinkedHashMap<>();
    /** Hand-written arena names from {@code arenas.yml}; kept across saves so a {@code set} never drops one. */
    private final Map<String, String> names = new LinkedHashMap<>();

    public ArenaRegistry(File dataFolder, Logger logger, GuardianRegistry guardians) {
        this.file = new File(dataFolder, "arenas.yml");
        this.logger = logger;
        this.guardians = guardians;
        load();
    }

    public Optional<Arena> get(String guardianId) {
        return Optional.ofNullable(arenas.get(guardianId));
    }

    /**
     * What the entry title calls the arena: the {@code name:} an op wrote under its section in
     * {@code arenas.yml}, else the Guardian's name (the id itself if the definition is gone).
     */
    public String displayName(String guardianId) {
        String named = names.get(guardianId);
        return named != null ? named : guardians.get(guardianId).map(GuardianDef::displayName).orElse(guardianId);
    }

    /** Every arena in the order it was loaded or set; a read-only view. */
    public Map<String, Arena> all() {
        return Collections.unmodifiableMap(arenas);
    }

    public Rule rule(String guardianId, Location at) {
        Arena arena = arenas.get(guardianId);
        if (arena == null) {
            GuardianDef def = guardians.get(guardianId).orElse(null);
            return def != null && def.dimension() == World.Environment.NORMAL ? Rule.ANYWHERE : Rule.NOT_READY;
        }
        return arena.contains(at) ? Rule.IN_ARENA : Rule.WRONG_PLACE;
    }

    public void set(Arena arena) {
        arenas.put(arena.guardianId(), arena);
        unresolved.remove(arena.guardianId());
        save();
    }

    public boolean clear(String guardianId) {
        boolean removed = arenas.remove(guardianId) != null | unresolved.remove(guardianId) != null;
        names.remove(guardianId);
        save();
        return removed;
    }

    private void load() {
        YamlConfiguration yaml;
        try {
            yaml = YamlFiles.load(file);
        } catch (IOException e) {
            // The next save rewrites the file from memory, which is empty now: keep what was there.
            File backup = new File(file.getParentFile(), file.getName() + ".unreadable");
            try {
                Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException copyFailed) {
                logger.log(Level.WARNING, "Could not back up " + file, copyFailed);
            }
            logger.log(Level.WARNING, "Could not read " + file + "; no Guardian arenas are set (a copy is in " + backup + ")", e);
            return;
        }
        for (String id : yaml.getKeys(false)) {
            ConfigurationSection s = yaml.getConfigurationSection(id);
            if (s != null && s.isString("name")) {
                names.put(id, s.getString("name"));
            }
            World world = s == null ? null : Bukkit.getWorld(s.getString("world", ""));
            if (world == null) {
                logger.warning("Arena for " + id + " names a world that isn't loaded; skipping it.");
                if (s != null) {
                    unresolved.put(id, s.getValues(true));
                }
                continue;
            }
            arenas.put(id, new Arena(id, world, new BoundingBox(s.getDouble("min.x"), s.getDouble("min.y"),
                    s.getDouble("min.z"), s.getDouble("max.x"), s.getDouble("max.y"), s.getDouble("max.z"))));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        unresolved.forEach((id, values) -> values.forEach((path, value) -> {
            if (!(value instanceof ConfigurationSection)) {
                yaml.set(id + "." + path, value);
            }
        }));
        for (Arena arena : arenas.values()) {
            String id = arena.guardianId();
            BoundingBox box = arena.box();
            yaml.set(id + ".world", arena.world().getName());
            if (names.containsKey(id)) {
                yaml.set(id + ".name", names.get(id));
            }
            yaml.set(id + ".min.x", box.getMinX());
            yaml.set(id + ".min.y", box.getMinY());
            yaml.set(id + ".min.z", box.getMinZ());
            yaml.set(id + ".max.x", box.getMaxX());
            yaml.set(id + ".max.y", box.getMaxY());
            yaml.set(id + ".max.z", box.getMaxZ());
        }
        try {
            YamlFiles.saveAtomically(yaml, file);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Could not save " + file, e);
        }
    }
}
