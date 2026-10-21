package dev.sirbepy.mc.almanac.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.gui.PrestigeMenus;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.reward.EggMarket;
import dev.sirbepy.mc.almanac.reward.GooseKeeper;
import dev.sirbepy.mc.almanac.reward.Reward;
import dev.sirbepy.mc.almanac.reward.RewardClaims;
import dev.sirbepy.mc.almanac.trade.TradeManager;
import dev.sirbepy.mc.core.Players;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.function.Supplier;

/** {@code /almanac} opens the menu for everyone; give, reset and reload are ops only. */
public final class AlmanacCommand {

    private final AlmanacService service;
    private final AlmanacMenus menus;
    private final PrestigeMenus prestige;
    private final Announcer announcer;
    private final RewardClaims claims;
    private final EggMarket eggs;
    private final TradeManager trades;
    /** Reloads the config and sets.yml; returns why it failed, or null when it worked. */
    private final Supplier<String> reload;

    public AlmanacCommand(AlmanacService service, AlmanacMenus menus, PrestigeMenus prestige, Announcer announcer, RewardClaims claims,
                          EggMarket eggs, TradeManager trades, Supplier<String> reload) {
        this.service = service;
        this.menus = menus;
        this.prestige = prestige;
        this.announcer = announcer;
        this.claims = claims;
        this.eggs = eggs;
        this.trades = trades;
        this.reload = reload;
    }

    public void registerInto(Commands registrar) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("almanac")
                .executes(this::open)
                .then(Commands.literal("claim").executes(this::claim))
                .then(Commands.literal("prestige").executes(this::openPrestige))
                .then(Commands.literal("trade")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((c, builder) -> {
                                    Bukkit.getOnlinePlayers().forEach(online -> builder.suggest(online.getName()));
                                    return builder.buildFuture();
                                })
                                .executes(this::trade)))
                .then(Commands.literal("sell").then(Commands.literal("eggs").executes(this::sellEggs)))
                .then(Commands.literal("reload")
                        .requires(AlmanacCommand::isAdmin)
                        .executes(c -> {
                            String failure = reload.get();
                            if (failure == null) {
                                announcer.send(c.getSource().getSender(), "reloaded");
                            } else {
                                announcer.send(c.getSource().getSender(), "reload-failed", Placeholder.unparsed("reason", failure));
                            }
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("admin")
                        .requires(AlmanacCommand::isAdmin)
                        .then(Commands.literal("give")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .then(Commands.argument("piece", StringArgumentType.word())
                                                .suggests((c, builder) -> {
                                                    service.catalog().pieces().forEach(piece -> builder.suggest(piece.id()));
                                                    return builder.buildFuture();
                                                })
                                                .executes(this::give))))
                        .then(Commands.literal("regrant")
                                .then(Commands.argument("player", StringArgumentType.word())
                                        .then(Commands.argument("reward", StringArgumentType.word())
                                                .suggests((c, builder) -> {
                                                    for (Reward reward : Reward.values()) {
                                                        builder.suggest(reward.id());
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .executes(this::regrant))))
                        .then(Commands.literal("reset")
                                .then(Commands.argument("player", StringArgumentType.word()).executes(this::reset))));
        registrar.register(root.build(), "Browse your Almanac collections");
    }

    private static boolean isAdmin(CommandSourceStack source) {
        return source.getSender().hasPermission("almanac.admin");
    }

    private int open(CommandContext<CommandSourceStack> c) {
        if (c.getSource().getSender() instanceof Player player) {
            menus.open(player);
        } else {
            announcer.send(c.getSource().getSender(), "players-only");
        }
        return Command.SINGLE_SUCCESS;
    }

    private int openPrestige(CommandContext<CommandSourceStack> c) {
        if (c.getSource().getSender() instanceof Player player) {
            prestige.open(player);
        } else {
            announcer.send(c.getSource().getSender(), "players-only");
        }
        return Command.SINGLE_SUCCESS;
    }

    private int trade(CommandContext<CommandSourceStack> c) {
        if (!(c.getSource().getSender() instanceof Player player)) {
            announcer.send(c.getSource().getSender(), "players-only");
            return Command.SINGLE_SUCCESS;
        }
        String name = StringArgumentType.getString(c, "player");
        Player other = Bukkit.getPlayerExact(name);
        if (other == null) {
            announcer.send(player, "trade-offline", Placeholder.unparsed("player", name));
        } else {
            trades.request(player, other);
        }
        return Command.SINGLE_SUCCESS;
    }

    private int claim(CommandContext<CommandSourceStack> c) {
        if (!(c.getSource().getSender() instanceof Player player)) {
            announcer.send(c.getSource().getSender(), "players-only");
            return Command.SINGLE_SUCCESS;
        }
        var deliveries = claims.claim(player);
        if (deliveries.isEmpty()) {
            announcer.send(player, "claim-nothing");
        }
        for (var delivery : deliveries) {
            if (delivery.goose() != null) {
                tellGoose(player, delivery.goose());
            } else if (delivery.given()) {
                announcer.send(player, "claimed", Placeholder.unparsed("reward", delivery.reward().label()));
            } else {
                announcer.send(player, "claim-no-room");
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private void tellGoose(Player player, GooseKeeper.Outcome outcome) {
        switch (outcome.claim()) {
            case SPAWNED -> announcer.send(player, "claimed", Placeholder.unparsed("reward", Reward.GOLDEN_GOOSE.label()));
            case RECLAIMED -> announcer.send(player, "goose-reclaimed");
            case ALIVE -> announcer.send(player, "goose-alive", Placeholder.unparsed("where", outcome.where().getBlockX()
                    + " " + outcome.where().getBlockY() + " " + outcome.where().getBlockZ()));
            case COOLDOWN -> announcer.send(player, "goose-cooldown", Placeholder.unparsed("days", String.valueOf(outcome.daysLeft())));
            case NOT_ENTITLED -> announcer.send(player, "goose-lost-owner");
        }
    }

    private int sellEggs(CommandContext<CommandSourceStack> c) {
        if (!(c.getSource().getSender() instanceof Player player)) {
            announcer.send(c.getSource().getSender(), "players-only");
            return Command.SINGLE_SUCCESS;
        }
        var sale = eggs.sell(player);
        switch (sale.result()) {
            case SOLD -> announcer.send(player, "sell-done", Placeholder.unparsed("count", String.valueOf(sale.count())),
                    Placeholder.unparsed("coins", String.format(java.util.Locale.ROOT, "%.0f", sale.coins())),
                    Placeholder.unparsed("left", String.valueOf(sale.left())));
            case NONE -> announcer.send(player, "sell-none");
            case CAPPED -> announcer.send(player, "sell-capped",
                    Placeholder.unparsed("cap", String.valueOf(service.config().eggDailyCap())));
            case NO_ECONOMY -> announcer.send(player, "sell-no-economy");
        }
        return Command.SINGLE_SUCCESS;
    }

    private int regrant(CommandContext<CommandSourceStack> c) {
        var sender = c.getSource().getSender();
        String rewardId = StringArgumentType.getString(c, "reward");
        Reward reward = Reward.byId(rewardId).orElse(null);
        if (reward == null) {
            announcer.send(sender, "unknown-reward", Placeholder.unparsed("reward", rewardId));
            return Command.SINGLE_SUCCESS;
        }
        UUID target = target(c);
        if (target != null) {
            service.collection(target).rewards().requeue(reward.id());
            service.store().save(target);
            releaseIfOffline(target);
            announcer.send(sender, "regranted", Placeholder.unparsed("reward", reward.label()),
                    Placeholder.unparsed("player", StringArgumentType.getString(c, "player")));
        }
        return Command.SINGLE_SUCCESS;
    }

    private int give(CommandContext<CommandSourceStack> c) {
        var sender = c.getSource().getSender();
        String pieceId = StringArgumentType.getString(c, "piece");
        Piece piece = service.catalog().piece(pieceId).orElse(null);
        if (piece == null) {
            announcer.send(sender, "unknown-piece", Placeholder.unparsed("piece", pieceId));
            return Command.SINGLE_SUCCESS;
        }
        UUID target = target(c);
        if (target == null) {
            return Command.SINGLE_SUCCESS;
        }
        var grant = service.grant(target, piece);
        Player online = Bukkit.getPlayer(target);
        if (online != null) {
            announcer.announce(online, grant);
        }
        releaseIfOffline(target);
        announcer.send(sender, "gave", Placeholder.unparsed("piece", piece.name()),
                Placeholder.unparsed("player", StringArgumentType.getString(c, "player")));
        return Command.SINGLE_SUCCESS;
    }

    private int reset(CommandContext<CommandSourceStack> c) {
        UUID target = target(c);
        if (target != null) {
            service.reset(target);
            releaseIfOffline(target);
            announcer.send(c.getSource().getSender(), "reset",
                    Placeholder.unparsed("player", StringArgumentType.getString(c, "player")));
        }
        return Command.SINGLE_SUCCESS;
    }

    /** An admin edit of someone who is offline loads their file; drop it again so the cache only holds players on the server. */
    private void releaseIfOffline(UUID target) {
        if (Bukkit.getPlayer(target) == null) {
            service.store().unload(target);
        }
    }

    private UUID target(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "player");
        UUID id = Players.idOf(name);
        if (id == null) {
            announcer.send(c.getSource().getSender(), "unknown-player", Placeholder.unparsed("player", name));
        }
        return id;
    }
}
