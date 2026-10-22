package dev.sirbepy.mc.almanac.drop;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.data.PlayerCollection;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.Tier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.LongSupplier;

/** One roll per valid event: at most one piece, rarest tier first, straight into the player's storage. */
public final class DropEngine {

    private final AlmanacService service;
    private final Random random;
    private final LongSupplier clock;
    private final Map<UUID, Long> lastBreedingRoll = new HashMap<>();
    // Kept past forget() on purpose: logging out and back in must not cut the lock short.
    private final Map<UUID, Long> lastDrop = new HashMap<>();

    public DropEngine(AlmanacService service, Random random, LongSupplier clock) {
        this.service = service;
        this.random = random;
        this.clock = clock;
    }

    /**
     * Empty when nothing dropped, when the player's last drop is still inside the lock, or when a breeding roll is
     * still cooling down. A tier with no piece eligible for this context is skipped without a roll.
     */
    public Optional<AlmanacService.Grant> roll(UUID player, Category category, DropContext context) {
        if (locked(player)) {
            return Optional.empty();
        }
        if (category == Category.BREEDING && !startBreedingCooldown(player)) {
            return Optional.empty();
        }
        double multiplier = service.dropMultiplier(player);
        DropContext effective = service.config().ignoreRestrictions() ? DropContext.any() : context;
        for (Tier tier : Tier.values()) {
            List<Piece> pool = service.catalog().piecesOf(category, tier).stream().filter(piece -> piece.eligible(effective)).toList();
            if (pool.isEmpty()) {
                continue;
            }
            if (random.nextDouble() < chance(category, tier, multiplier)) {
                Piece piece = pick(player, pool);
                lastDrop.put(player, clock.getAsLong());
                return Optional.of(service.grant(player, piece));
            }
        }
        return Optional.empty();
    }

    /** One drop of any kind starts the lock for every category, so a big farm can't hand out the whole book at once. */
    private boolean locked(UUID player) {
        Long last = lastDrop.get(player);
        if (last == null) {
            return false;
        }
        if (clock.getAsLong() - last < service.config().dropLockMillis()) {
            return true;
        }
        lastDrop.remove(player);
        return false;
    }

    /** The final per-tier chance, capped so stacked multipliers can't make collecting trivial. */
    public double chance(Category category, Tier tier, double multiplier) {
        var config = service.config();
        return Math.min(config.baseChance(category, tier) * multiplier, config.maxFinalChance());
    }

    private Piece pick(UUID player, List<Piece> pool) {
        PlayerCollection owned = service.collection(player);
        List<Piece> missing = pool.stream().filter(piece -> !owned.owns(piece.id())).toList();
        List<Piece> from = !missing.isEmpty() && random.nextDouble() < service.config().missingBias() ? missing : pool;
        return from.get(random.nextInt(from.size()));
    }

    /** A roll that misses still uses the window, otherwise a pen of animals could re-roll every few seconds. */
    private boolean startBreedingCooldown(UUID player) {
        long now = clock.getAsLong();
        Long last = lastBreedingRoll.get(player);
        if (last != null && now - last < service.config().breedingCooldownMillis()) {
            return false;
        }
        lastBreedingRoll.put(player, now);
        return true;
    }

    public void forget(UUID player) {
        lastBreedingRoll.remove(player);
    }
}
