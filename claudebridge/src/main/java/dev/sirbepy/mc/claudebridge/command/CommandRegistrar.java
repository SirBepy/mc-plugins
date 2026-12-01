package dev.sirbepy.mc.claudebridge.command;

import io.papermc.paper.command.brigadier.Commands;

/**
 * Registers the plain-string {@code /shenron} and {@code /claude} commands, mirroring Names'
 * CommandRegistrar, plus the console-only {@code /claudebridge heartbeat} Brigadier command.
 * Both talk commands are registered for everyone (so both tab-complete); {@code /claude} refuses
 * a player outside config's claude-allowed-uuids itself, with a message that points to /shenron.
 */
public final class CommandRegistrar {

    private CommandRegistrar() {
    }

    public static void register(Commands commands, ClaudeCommand shenronCommand, ClaudeCommand claudeCommand,
            HeartbeatCommand heartbeatCommand) {
        commands.register("shenron", "Speak to Shenron.", shenronCommand);
        commands.register("claude", "Talk to Claude (server owners only).", claudeCommand);
        heartbeatCommand.registerInto(commands);
    }
}
