package dev.sirbepy.mc.dragonballs.debt;

import dev.sirbepy.mc.dragonballs.CoinFormat;
import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Keeps the debt curse on indebted players. Effects are short and renewed each visit, so they fade
 * by themselves once the debt drops (nothing to clean up), and they derive from the ledger, so
 * death and relog need no special handling. Only ledger debtors are visited, never every player.
 */
public final class DebtCurseTask implements Runnable {

    private final DebtLedger ledger;
    private final Supplier<DragonBallsConfig> config;
    /** The tier each player was last told about, so a notice fires only when it changes; absent = 0. */
    private final Map<UUID, Integer> noticed = new HashMap<>();
    private int lastVisitCount;

    public DebtCurseTask(DebtLedger ledger, Supplier<DragonBallsConfig> config) {
        this.ledger = ledger;
        this.config = config;
    }

    @Override
    public void run() {
        // Debtors plus anyone whose last notice was a curse: the latter just paid off, and still
        // needs the "lifted" notice even though they have left the ledger.
        Set<UUID> candidates = new HashSet<>(ledger.debtors());
        candidates.addAll(noticed.keySet());
        int visited = 0;
        for (UUID id : candidates) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                check(player);
                visited++;
            }
        }
        lastVisitCount = visited;
    }

    /** Online players the last run looked at; lets tests prove offline debtors are skipped. */
    int lastVisitCount() {
        return lastVisitCount;
    }

    /** Also called straight from join and respawn so the curse doesn't wait for the next run. */
    public void check(Player player) {
        DebtCurse curse = config.get().debtCurse();
        double owed = ledger.debtOf(player.getUniqueId());
        int tier = curse.tierFor(owed);
        notifyOnChange(player, curse, owed, tier);
        GameMode mode = player.getGameMode();
        if (tier == 0 || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) {
            return;
        }
        for (DebtCurse.Effect effect : curse.tier(tier).effects()) {
            // Ambient keeps the particles faint; the icon stays so the player can see why they're slowed.
            player.addPotionEffect(new PotionEffect(effect.type(), curse.durationTicks(), effect.level() - 1,
                    true, true, true));
        }
    }

    private void notifyOnChange(Player player, DebtCurse curse, double owed, int tier) {
        int previous = noticed.getOrDefault(player.getUniqueId(), 0);
        if (tier == previous) {
            return;
        }
        if (tier == 0) {
            noticed.remove(player.getUniqueId());
        } else {
            noticed.put(player.getUniqueId(), tier);
        }
        String key = tier == 0 ? "debt-curse-lifted" : tier > previous ? "debt-curse-up" : "debt-curse-down";
        config.get().messages().send(player, key,
                Placeholder.unparsed("debt", CoinFormat.format(owed)),
                Placeholder.unparsed("tier", String.valueOf(tier)),
                Placeholder.unparsed("effects", tier == 0 ? "" : curse.effectLabels(tier)));
    }
}
