package dev.sirbepy.mc.almanac.model;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

/** Every set and piece from sets.yml, indexed for the drop engine and the menus. */
public final class Catalog {

    private final Map<String, PieceSet> sets = new LinkedHashMap<>();
    private final Map<String, Piece> pieces = new LinkedHashMap<>();

    /** Skips (and logs) a broken set or piece instead of failing, so one typo can't disable the plugin. */
    public static Catalog parse(ConfigurationSection root, Logger log) {
        Catalog catalog = new Catalog();
        ConfigurationSection section = root == null ? null : root.getConfigurationSection("sets");
        if (section == null) {
            log.warning("sets.yml has no 'sets' section; the Almanac has nothing to collect.");
            return catalog;
        }
        for (String setId : section.getKeys(false)) {
            ConfigurationSection def = section.getConfigurationSection(setId);
            Optional<Category> category = def == null ? Optional.empty() : Category.parse(def.getString("category", ""));
            if (category.isEmpty()) {
                log.warning("Skipping set '" + setId + "': missing or unknown category.");
                continue;
            }
            List<Piece> members = new ArrayList<>();
            for (Map<?, ?> raw : def.getMapList("pieces")) {
                Piece piece = piece(raw, setId, category.get(), log);
                if (piece == null) {
                    continue;
                }
                if (catalog.pieces.containsKey(piece.id())) {
                    log.warning("Skipping duplicate piece id '" + piece.id() + "' in set '" + setId + "'.");
                    continue;
                }
                members.add(piece);
                catalog.pieces.put(piece.id(), piece);
            }
            if (members.isEmpty()) {
                log.warning("Skipping set '" + setId + "': no valid pieces.");
                continue;
            }
            catalog.sets.put(setId, new PieceSet(setId, def.getString("name", setId), category.get(),
                    def.getString("bonus", ""), members));
        }
        return catalog;
    }

    private static Piece piece(Map<?, ?> raw, String setId, Category category, Logger log) {
        String id = text(raw, "id", null);
        Optional<Tier> tier = Tier.parse(text(raw, "tier", ""));
        Material icon = Material.matchMaterial(text(raw, "icon", ""));
        // A block-only material (WATER, FIRE) can't be an ItemStack, so it would throw when a menu opens.
        if (id == null || tier.isEmpty() || icon == null || !icon.isItem()) {
            log.warning("Skipping a piece in set '" + setId + "': needs an id, a tier and a valid icon (" + raw + ").");
            return null;
        }
        Set<String> sources = keys(raw, "sources");
        Set<String> biomes = keys(raw, "biomes");
        List<Set<Condition>> when = new ArrayList<>();
        for (Object alternative : list(raw, "when")) {
            Set<Condition> all = EnumSet.noneOf(Condition.class);
            for (String part : alternative.toString().split("\\+")) {
                Optional<Condition> condition = Condition.parse(part);
                if (condition.isEmpty()) {
                    log.warning("Skipping a piece in set '" + setId + "': unknown condition '" + part.trim() + "' (" + raw + ").");
                    return null;
                }
                all.add(condition.get());
            }
            when.add(all);
        }
        return new Piece(id, text(raw, "name", id), text(raw, "description", ""), category, setId, tier.get(),
                Boolean.parseBoolean(text(raw, "soulbound", "false")), icon, Set.copyOf(sources), Set.copyOf(biomes), List.copyOf(when));
    }

    private static Set<String> keys(Map<?, ?> raw, String key) {
        Set<String> values = new LinkedHashSet<>();
        for (Object value : list(raw, key)) {
            values.add(value.toString().trim().toLowerCase(Locale.ROOT));
        }
        return values;
    }

    private static List<?> list(Map<?, ?> raw, String key) {
        return raw.get(key) instanceof List<?> values ? values : List.of();
    }

    private static String text(Map<?, ?> raw, String key, String fallback) {
        Object value = raw.get(key);
        return value == null ? fallback : value.toString();
    }

    /**
     * Things the menus would silently clip: a set with more pieces than a set page has slots, a category
     * with more sets than its page has, more categories than the main page has buttons.
     */
    public List<String> layoutWarnings(int maxPiecesPerSet, int maxSetsPerCategory, int maxCategories) {
        List<String> warnings = new ArrayList<>();
        for (PieceSet set : sets.values()) {
            if (set.pieces().size() > maxPiecesPerSet) {
                warnings.add("Set '" + set.id() + "' has " + set.pieces().size() + " pieces but its page shows only " + maxPiecesPerSet + ".");
            }
        }
        for (Category category : Category.values()) {
            int count = setsOf(category).size();
            if (count > maxSetsPerCategory) {
                warnings.add("Category '" + category.key() + "' has " + count + " sets but its page shows only " + maxSetsPerCategory + ".");
            }
        }
        if (Category.values().length > maxCategories) {
            warnings.add("There are " + Category.values().length + " categories but the main page has room for " + maxCategories + ".");
        }
        return warnings;
    }

    public Optional<PieceSet> set(String id) {
        return Optional.ofNullable(sets.get(id));
    }

    public Optional<Piece> piece(String id) {
        return Optional.ofNullable(pieces.get(id));
    }

    public Collection<PieceSet> sets() {
        return sets.values();
    }

    public Collection<Piece> pieces() {
        return pieces.values();
    }

    public List<PieceSet> setsOf(Category category) {
        return sets.values().stream().filter(set -> set.category() == category).toList();
    }

    public List<Piece> piecesOf(Category category, Tier tier) {
        return pieces.values().stream().filter(piece -> piece.category() == category && piece.tier() == tier).toList();
    }
}
