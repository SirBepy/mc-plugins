package dev.sirbepy.mc.core.gui;

import org.bukkit.plugin.messaging.Messenger;

import java.util.logging.Logger;

/**
 * The outgoing size check every treemod UI channel runs before {@code sendPluginMessage}. Paper
 * throws {@code MessageTooLargeException} (an IllegalArgumentException) for a payload over
 * {@link Messenger#MAX_MESSAGE_SIZE}, which would surface out of the player's command, so a channel
 * asks here first and falls back (a chest menu, or no send) when the payload does not fit.
 */
public final class PluginMessages {

    private PluginMessages() {
    }

    /** Whether {@code payload} fits Paper's outgoing limit; logs a warning naming the channel when it does not. */
    public static boolean fits(Logger log, String channel, byte[] payload) {
        return fits(log, channel, payload, Messenger.MAX_MESSAGE_SIZE);
    }

    /** {@link #fits(Logger, String, byte[])} against an explicit limit, for tests that cannot build a megabyte. */
    public static boolean fits(Logger log, String channel, byte[] payload, int limit) {
        if (payload.length <= limit) return true;
        log.warning("Not sending " + channel + ": payload is " + payload.length
                + " bytes, over the " + limit + " byte plugin-message limit");
        return false;
    }
}
