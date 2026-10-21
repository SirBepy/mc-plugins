package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.data.PlayerCollection;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.PieceSet;
import dev.sirbepy.mc.almanac.model.SetIds;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The one place that changes or reads collections. Bonuses are computed from owned pieces on every
 * query rather than stored, so a reset or a piece edit can never leave a stale bonus behind.
 */
public final class AlmanacService {

    /** {@code completed} is the set this grant just finished, if it did. */
    public record Grant(Piece piece, int count, Optional<PieceSet> completed) {
        public boolean isNew() {
            return count == 1;
        }
    }

    private Catalog catalog;
    private AlmanacConfig config;
    private final AlmanacStore store;

    public AlmanacService(Catalog catalog, AlmanacConfig config, AlmanacStore store) {
        this.catalog = catalog;
        this.config = config;
        this.store = store;
    }

    public void reload(Catalog catalog, AlmanacConfig config) {
        this.catalog = catalog;
        this.config = config;
    }

    public Catalog catalog() {
        return catalog;
    }

    public AlmanacConfig config() {
        return config;
    }

    public AlmanacStore store() {
        return store;
    }

    public PlayerCollection collection(UUID player) {
        return store.get(player);
    }

    public Grant grant(UUID player, Piece piece) {
        PlayerCollection collection = store.get(player);
        boolean completedBefore = isComplete(collection, setOf(piece));
        int count = collection.add(piece.id());
        store.save(player);
        PieceSet set = setOf(piece);
        Optional<PieceSet> completed = !completedBefore && isComplete(collection, set) ? Optional.of(set) : Optional.empty();
        return new Grant(piece, count, completed);
    }

    public void reset(UUID player) {
        store.get(player).clear();
        store.save(player);
    }

    private PieceSet setOf(Piece piece) {
        return catalog.set(piece.setId()).orElseThrow();
    }

    public static boolean isComplete(PlayerCollection collection, PieceSet set) {
        return set.pieces().stream().allMatch(piece -> collection.owns(piece.id()));
    }

    public boolean hasSet(UUID player, String setId) {
        return catalog.set(setId).map(set -> isComplete(store.get(player), set)).orElse(false);
    }

    public List<PieceSet> completedSets(UUID player) {
        PlayerCollection collection = store.get(player);
        return catalog.sets().stream().filter(set -> isComplete(collection, set)).toList();
    }

    /** Additive, so Harvesting Arts and Bountiful Harvest together are 2.5x, not 1.5 * 2. */
    public double dropMultiplier(UUID player) {
        double multiplier = 1;
        if (hasSet(player, SetIds.HARVESTING_ARTS)) {
            multiplier += config.harvestingArtsMultiplier();
        }
        if (hasSet(player, SetIds.BOUNTIFUL_HARVEST)) {
            multiplier += config.bountifulHarvestMultiplier();
        }
        return multiplier;
    }

    /** Master Botanist adds to Green Thumb's chance and is inert on its own. */
    public double greenThumbChance(UUID player) {
        if (!hasSet(player, SetIds.GREEN_THUMB)) {
            return 0;
        }
        double chance = config.greenThumbChance();
        if (hasSet(player, SetIds.MASTER_BOTANIST)) {
            chance += config.masterBotanistBonus();
        }
        return chance;
    }

    public double merchantBonus(UUID player) {
        return hasSet(player, SetIds.MERCHANTS_EYE) ? config.merchantsEyeBonus() : 0;
    }
}
