package dev.sirbepy.mc.dragonballs.debt;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.sirbepy.mc.core.econ.VaultEconomy;
import dev.sirbepy.mc.dragonballs.CoinFormat;
import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.function.Supplier;

/**
 * {@code /debt} shows what a player owes Shenron; {@code /debt pay [amount]} pays it from coins they
 * already hold, which {@link DebtPaydownEconomy} never touches since it only redirects new deposits.
 */
public final class DebtCommand {

    private final DebtLedger ledger;
    private final DebtCurseTask curse;
    private final Supplier<DragonBallsConfig> config;

    public DebtCommand(DebtLedger ledger, DebtCurseTask curse, Supplier<DragonBallsConfig> config) {
        this.ledger = ledger;
        this.curse = curse;
        this.config = config;
    }

    public void registerInto(Commands registrar) {
        registrar.register(Commands.literal("debt")
                .requires(source -> source.getSender() instanceof Player)
                .executes(ctx -> {
                    show((Player) ctx.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.literal("pay")
                        .executes(ctx -> {
                            pay((Player) ctx.getSource().getSender(), Double.MAX_VALUE);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.01))
                                .executes(ctx -> {
                                    pay((Player) ctx.getSource().getSender(),
                                            DoubleArgumentType.getDouble(ctx, "amount"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .build(), "See and pay your debt to Shenron");
    }

    void show(Player player) {
        double owed = ledger.debtOf(player.getUniqueId());
        if (owed <= 0) {
            config.get().messages().send(player, "debt-none");
            return;
        }
        config.get().messages().send(player, "debt-show", Placeholder.unparsed("debt", CoinFormat.format(owed)));
    }

    /** Pays the smallest of {@code wanted}, the debt and the balance. */
    void pay(Player player, double wanted) {
        double owed = ledger.debtOf(player.getUniqueId());
        if (owed <= 0) {
            config.get().messages().send(player, "debt-none");
            return;
        }
        Economy economy = VaultEconomy.find(Bukkit.getServer());
        double amount = economy == null ? 0 : Math.min(Math.min(wanted, owed), economy.getBalance(player));
        if (amount <= 0 || !economy.withdrawPlayer(player, amount).transactionSuccess()) {
            config.get().messages().send(player, "debt-pay-failed");
            return;
        }
        ledger.payDown(player.getUniqueId(), amount);
        config.get().messages().send(player, "debt-paid",
                Placeholder.unparsed("paid", CoinFormat.format(amount)),
                Placeholder.unparsed("debt", CoinFormat.format(ledger.debtOf(player.getUniqueId()))));
        curse.check(player);
    }
}
