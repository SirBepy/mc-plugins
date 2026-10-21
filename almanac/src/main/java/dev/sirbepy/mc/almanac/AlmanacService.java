package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.data.PlayerCollection;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.PieceSet;
import dev.sirbepy.mc.almanac.model.SetIds;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.reward.Blessing;
import dev.sirbepy.mc.almanac.reward.Reward;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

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
    private final List<Consumer<UUID>> changeListeners = new java.util.ArrayList<>();
    private BiConsumer<UUID, Blessing> onBlessing = (id, blessing) -> { };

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
        if (completed.isPresent()) {
            syncRewards(player);
        }
        fireChange(player);
        return new Grant(piece, count, completed);
    }

    public void reset(UUID player) {
        store.get(player).clear();
        store.save(player);
        fireChange(player);
    }

    private void fireChange(UUID player) {
        changeListeners.forEach(listener -> listener.accept(player));
    }

    /** Called after a player's pieces change (a grant or a reset), so titles can follow set ownership. */
    public void onChange(Consumer<UUID> listener) {
        changeListeners.add(listener);
    }

    /** Called once per newly granted Archivist's Blessing, after its title and aura are equipped. */
    public void onBlessing(BiConsumer<UUID, Blessing> listener) {
        this.onBlessing = listener;
    }

    /** True when the activity has sets and the player owns every piece of every one of them. */
    public boolean hasAllSets(UUID player, Category category) {
        var sets = catalog.setsOf(category);
        PlayerCollection collection = store.get(player);
        return !sets.isEmpty() && sets.stream().allMatch(set -> isComplete(collection, set));
    }

    /** Whether the player's collection currently earns {@code reward}. */
    public boolean earned(UUID player, Reward reward) {
        return reward.isCosmetic() ? hasAllSets(player, reward.completion()) : hasSet(player, reward.setId());
    }

    /**
     * Grants the Archivist's Blessing of every activity the player has finished and not been blessed for.
     * The flag is stored, so a later reset or a changed catalog never takes a title back or grants it twice.
     * A first title or aura equips itself, so the new look shows without a trip to the menu.
     */
    private void syncBlessings(UUID player) {
        var state = store.get(player).rewards();
        for (Blessing blessing : Blessing.values()) {
            if (!hasAllSets(player, blessing.category()) || !state.grantBlessing(blessing.id())) {
                continue;
            }
            if (state.equippedTitle() == null) {
                state.setEquippedTitle(blessing.titleId());
            }
            if (state.equippedAura() == null) {
                state.setEquippedAura(blessing.aura().id());
            }
            store.save(player);
            onBlessing.accept(player, blessing);
        }
    }

    /**
     * Queues every unique reward whose set the player has completed and never been handed, returning the
     * ones newly queued. Safe to repeat: a delivered or already waiting reward is skipped, which is also
     * what picks up sets finished before the reward existed.
     */
    public List<Reward> syncRewards(UUID player) {
        syncBlessings(player);
        var state = store.get(player).rewards();
        List<Reward> queued = new java.util.ArrayList<>();
        for (Reward reward : Reward.values()) {
            if (earned(player, reward) && state.queue(reward.id())) {
                queued.add(reward);
            }
        }
        if (!queued.isEmpty()) {
            store.save(player);
        }
        return queued;
    }

    /** How many copies of the piece the player may give away: duplicates only, and never a soulbound piece. */
    public int tradable(UUID player, String pieceId) {
        Piece piece = catalog.piece(pieceId).orElse(null);
        if (piece == null || piece.soulbound()) {
            return 0;
        }
        return Math.max(0, store.get(player).count(pieceId) - 1);
    }

    /** What a swap did: {@code ok} false means nothing changed; the lists are the sets each side just finished. */
    public record Swap(boolean ok, List<PieceSet> completedForFirst, List<PieceSet> completedForSecond) {
        static final Swap FAILED = new Swap(false, List.of(), List.of());
    }

    /**
     * Moves {@code firstGives} to {@code second} and {@code secondGives} to {@code first} as one step. Both
     * offers are checked against what each player owns right now (so an offer made earlier, or after an admin
     * reset, can't be honoured past what is really there) before anything moves, and a failed save puts both
     * collections back, so the swap happens completely or not at all. Callers run on the main thread, which is
     * the lock: nothing else can change a collection between the check and the write.
     */
    public Swap swap(UUID first, Map<String, Integer> firstGives, UUID second, Map<String, Integer> secondGives) {
        if (first.equals(second) || firstGives.isEmpty() && secondGives.isEmpty()
                || !covers(first, firstGives) || !covers(second, secondGives)) {
            return Swap.FAILED;
        }
        PlayerCollection a = store.get(first);
        PlayerCollection b = store.get(second);
        Map<String, Integer> beforeA = new java.util.LinkedHashMap<>(a.counts());
        Map<String, Integer> beforeB = new java.util.LinkedHashMap<>(b.counts());
        List<PieceSet> doneA = completedSets(first);
        List<PieceSet> doneB = completedSets(second);
        move(a, b, firstGives);
        move(b, a, secondGives);
        if (!store.save(first) || !store.save(second)) {
            a.restore(beforeA);
            b.restore(beforeB);
            store.save(first);
            store.save(second);
            return Swap.FAILED;
        }
        List<PieceSet> newA = completedSets(first).stream().filter(set -> !doneA.contains(set)).toList();
        List<PieceSet> newB = completedSets(second).stream().filter(set -> !doneB.contains(set)).toList();
        syncRewards(first);
        syncRewards(second);
        fireChange(first);
        fireChange(second);
        return new Swap(true, newA, newB);
    }

    private boolean covers(UUID player, Map<String, Integer> gives) {
        return gives.entrySet().stream().allMatch(give -> give.getValue() > 0 && give.getValue() <= tradable(player, give.getKey()));
    }

    private static void move(PlayerCollection from, PlayerCollection to, Map<String, Integer> gives) {
        gives.forEach((pieceId, amount) -> {
            from.remove(pieceId, amount);
            to.add(pieceId, amount);
        });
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

    /**
     * Shiny odds for a baby: base, plus Gentle Hand's bonus, times the inheritance multiplier once when a
     * parent is shiny, and the cap applied last so it is a real ceiling. A null breeder gets the base.
     */
    public double shinyChance(UUID breeder, boolean parentShiny) {
        double chance = config.shinyBase();
        if (breeder != null && hasSet(breeder, SetIds.GENTLE_HAND)) {
            chance += config.shinyGentleHandBonus();
        }
        if (parentShiny) {
            chance *= config.shinyInheritance();
        }
        return Math.min(chance, config.shinyCap());
    }

    /** Extra wool for a hand shear that dropped {@code wool}: Keeper of the Herd's share, rounded. */
    public int extraWool(UUID player, int wool) {
        if (!hasSet(player, SetIds.KEEPER_OF_THE_HERD)) {
            return 0;
        }
        return (int) Math.max(0, Math.round(wool * config.keeperWoolBonus()));
    }
}
