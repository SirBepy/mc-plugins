package dev.sirbepy.mc.almanac.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.core.Players;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

/** {@code /almanac} opens the menu for everyone; give, reset and reload are ops only. */
public final class AlmanacCommand {

    private final AlmanacService service;
    private final AlmanacMenus menus;
    private final Announcer announcer;
    private final Runnable reload;

    public AlmanacCommand(AlmanacService service, AlmanacMenus menus, Announcer announcer, Runnable reload) {
        this.service = service;
        this.menus = menus;
        this.announcer = announcer;
        this.reload = reload;
    }

    public void registerInto(Commands registrar) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("almanac")
                .executes(this::open)
                .then(Commands.literal("reload")
                        .requires(AlmanacCommand::isAdmin)
                        .executes(c -> {
                            reload.run();
                            announcer.send(c.getSource().getSender(), "reloaded");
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
        announcer.send(sender, "gave", Placeholder.unparsed("piece", piece.name()),
                Placeholder.unparsed("player", StringArgumentType.getString(c, "player")));
        return Command.SINGLE_SUCCESS;
    }

    private int reset(CommandContext<CommandSourceStack> c) {
        UUID target = target(c);
        if (target != null) {
            service.reset(target);
            announcer.send(c.getSource().getSender(), "reset",
                    Placeholder.unparsed("player", StringArgumentType.getString(c, "player")));
        }
        return Command.SINGLE_SUCCESS;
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
