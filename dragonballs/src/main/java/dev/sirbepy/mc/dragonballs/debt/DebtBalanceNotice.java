package dev.sirbepy.mc.dragonballs.debt;

import dev.sirbepy.mc.dragonballs.CoinFormat;
import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Shows a debt under Essentials' {@code /balance}. Essentials only knows its own balance, which reads
 * 0 for a debtor because the debt lives in the dragonballs ledger, so a line follows its reply:
 * {@code /balance} tells a debtor what they owe Shenron and which curse that puts on them, and an
 * admin's {@code /balance <player>} says the same about that player (otherwise a debtor's 0 reads as
 * "owes nothing"). Nobody without a debt sees anything extra.
 *
 * <p>Essentials has no hook for third-party figures (its balance text is a fixed locale string with
 * only the amount in it, and its balance comes from its own user data, not Vault), so this listens
 * to the command instead. It runs at MONITOR and sends a tick later, so the line lands after
 * Essentials' own and never for a command something cancelled. Console and RCON are not covered,
 * since their output cannot be sent a tick later; {@code dragonballs debt <player>} serves them.
 */
public final class DebtBalanceNotice implements Listener {

    private static final String BALANCE_OWN_PERMISSION = "essentials.balance";
    private static final String BALANCE_OTHERS_PERMISSION = "essentials.balance.others";

    private final JavaPlugin plugin;
    private final DebtService debt;
    private final Supplier<DragonBallsConfig> config;

    public DebtBalanceNotice(JavaPlugin plugin, DebtService debt, Supplier<DragonBallsConfig> config) {
        this.plugin = plugin;
        this.debt = debt;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String[] words = event.getMessage().trim().split("\\s+");
        if (words.length == 0 || !isEssentialsBalance(words[0])) {
            return;
        }
        Player sender = event.getPlayer();
        String targetName = words.length > 1 ? words[1] : null;
        OfflinePlayer target = sender;
        if (targetName != null && !targetName.equalsIgnoreCase(sender.getName())) {
            target = resolve(targetName);
            if (target == null || !sender.hasPermission(BALANCE_OTHERS_PERMISSION)) {
                return;
            }
        } else if (!sender.hasPermission(BALANCE_OWN_PERMISSION)) {
            return;
        }
        OfflinePlayer shown = target;
        // Essentials answers within this tick; the debt line goes after it.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (sender.isOnline()) {
                notice(sender, shown);
            }
        });
    }

    private void notice(Player to, OfflinePlayer about) {
        double owed = debt.debtOf(about.getUniqueId());
        if (owed <= 0) {
            return;
        }
        DragonBallsConfig cfg = config.get();
        int tier = cfg.debtCurse().tierFor(owed);
        boolean self = about.getUniqueId().equals(to.getUniqueId());
        cfg.messages().send(to, self ? "balance-debt" : "balance-debt-other",
                Placeholder.unparsed("player", about.getName() == null ? "?" : about.getName()),
                Placeholder.unparsed("debt", CoinFormat.format(owed)),
                Placeholder.unparsed("curse", tier == 0 ? "" : " (" + cfg.debtCurse().effectLabels(tier) + ")"));
    }

    /**
     * True when {@code token} ("/bal", "/essentials:balance", any alias Essentials registered) is
     * Essentials' own balance command: it resolves to the very instance behind
     * {@code essentials:balance}, so another plugin shadowing the bare name is not matched.
     */
    private static boolean isEssentialsBalance(String token) {
        CommandMap commands = Bukkit.getCommandMap();
        Command balance = commands.getCommand("essentials:balance");
        if (balance == null) {
            return false;
        }
        String label = token.startsWith("/") ? token.substring(1) : token;
        return commands.getCommand(label.toLowerCase(Locale.ROOT)) == balance;
    }

    private static OfflinePlayer resolve(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online == null) {
            online = Bukkit.getPlayer(name);
        }
        return online != null ? online : Bukkit.getOfflinePlayerIfCached(name);
    }
}
