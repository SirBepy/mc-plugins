package dev.sirbepy.mc.core;

import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;

/** Who ran a command, for commands only the server itself may run. */
public final class Senders {

    private Senders() {
    }

    /** The server console or RCON, never a player, op or not. */
    public static boolean isConsole(CommandSender sender) {
        return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
    }
}
