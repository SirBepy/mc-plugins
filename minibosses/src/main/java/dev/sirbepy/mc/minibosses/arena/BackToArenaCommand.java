package dev.sirbepy.mc.minibosses.arena;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * {@code /backtoarena}: a fighter whose fight glitched them out of place is put back on safe ground
 * inside their arena. Open to everyone; {@code /backtoarena <player>} is for ops sending someone else.
 * It only moves someone who is still locked in a fight, so it can never be used to leave one or to
 * get a game mode back.
 */
public final class BackToArenaCommand implements TabExecutor {

    public static final String PERMISSION = "minibosses.backtoarena";
    public static final String PERMISSION_OTHERS = "minibosses.backtoarena.others";
    /** Long enough that holding the command down doesn't churn teleports, short enough to retry a bad landing. */
    public static final long COOLDOWN_MILLIS = 5_000L;

    private final ArenaFights fights;
    private final LongSupplier now;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public BackToArenaCommand(ArenaFights fights, LongSupplier now) {
        this.fights = fights;
        this.now = now;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        Player target;
        if (args.length == 0) {
            if (!(sender instanceof Player self)) {
                return reply(sender, "Name a player: /backtoarena <player>.");
            }
            target = self;
        } else {
            if (!sender.hasPermission(PERMISSION_OTHERS)) {
                return reply(sender, "You can only send yourself back.");
            }
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                return reply(sender, "No player called " + args[0] + " is online.");
            }
        }
        boolean self = target.equals(sender);
        if (!fights.isFighter(target)) {
            return reply(sender, self ? "You are not in a Guardian fight." : target.getName() + " is not in a Guardian fight.");
        }
        Long last = lastUse.get(target.getUniqueId());
        long wait = last == null ? 0 : last + COOLDOWN_MILLIS - now.getAsLong();
        if (wait > 0) {
            return reply(sender, "Wait " + (wait + 999) / 1000 + "s before using this again.");
        }
        if (!fights.sendBack(target)) {
            return reply(sender, "The arena has no safe ground to put " + (self ? "you" : target.getName()) + " on.");
        }
        lastUse.put(target.getUniqueId(), now.getAsLong());
        target.sendMessage(Component.text("The arena sets you back on your feet.", NamedTextColor.GOLD));
        if (!self) {
            reply(sender, "Sent " + target.getName() + " back to the arena.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
            @NotNull String[] args) {
        if (args.length != 1 || !sender.hasPermission(PERMISSION_OTHERS)) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
    }

    private static boolean reply(CommandSender sender, String message) {
        sender.sendMessage(Component.text(message, NamedTextColor.RED));
        return true;
    }
}
