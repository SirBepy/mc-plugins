package dev.sirbepy.mc.dragonballs.command;

import com.mojang.brigadier.Command;
import dev.sirbepy.mc.dragonballs.CoinFormat;
import dev.sirbepy.mc.dragonballs.config.DragonBallsConfig;
import dev.sirbepy.mc.dragonballs.debt.DebtCurse;
import dev.sirbepy.mc.dragonballs.debt.DebtService;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.function.Supplier;

/**
 * {@code /debt}: any player sees their own debt to Shenron, the curse tier it puts them in and the
 * debt at which the next tier starts. Their Essentials balance can only show 0 (the debt lives in the
 * dragonballs ledger), so this is the one place a player can read the amount. Plain chat text only,
 * so it reads the same for Bedrock players.
 */
public final class DebtCommand {

    private final Supplier<DragonBallsConfig> config;

    public DebtCommand(Supplier<DragonBallsConfig> config) {
        this.config = config;
    }

    public void registerInto(Commands registrar) {
        registrar.register(Commands.literal("debt")
                .requires(src -> src.getSender() instanceof Player)
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player player) {
                        DebtService debt = Bukkit.getServicesManager().load(DebtService.class);
                        report(player, config.get(), debt == null ? 0 : debt.debtOf(player.getUniqueId()));
                    }
                    return Command.SINGLE_SUCCESS;
                })
                .build(), "See how much you owe Shenron");
    }

    /** Sends the message matching where {@code owed} sits relative to the curse tiers. */
    static void report(Audience to, DragonBallsConfig cfg, double owed) {
        DebtCurse curse = cfg.debtCurse();
        if (owed <= 0) {
            cfg.messages().send(to, "debt-none");
            return;
        }
        int tier = curse.tierFor(owed);
        double next = curse.nextThreshold(owed);
        var debt = Placeholder.unparsed("debt", CoinFormat.format(owed));
        var nextTag = Placeholder.unparsed("next", next < 0 ? "" : CoinFormat.format(next));
        if (tier == 0) {
            cfg.messages().send(to, next < 0 ? "debt-no-curse" : "debt-below-curse", debt, nextTag);
            return;
        }
        cfg.messages().send(to, next < 0 ? "debt-curse-max" : "debt-curse-status", debt, nextTag,
                Placeholder.unparsed("tier", String.valueOf(tier)),
                Placeholder.unparsed("tiers", String.valueOf(curse.tierCount())),
                Placeholder.unparsed("effects", curse.effectLabels(tier)));
    }
}
