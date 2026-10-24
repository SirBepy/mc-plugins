package dev.sirbepy.mc.core.gui;

import org.bukkit.plugin.messaging.Messenger;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * The one outgoing send every treemod UI channel uses in place of {@code sendPluginMessage}. Paper
 * throws {@code MessageTooLargeException} (an IllegalArgumentException) for a payload over
 * {@link Messenger#MAX_MESSAGE_SIZE}, which would surface out of the player's command, so
 * {@link #send} checks the size first and the channel falls back (a chest menu, or no send) when it
 * does not fit.
 */
public final class PluginMessages {

    private PluginMessages() {
    }

    /** Whether {@code payload} fits {@code limit} (inclusive); logs a warning naming the channel when it does not. */
    public static boolean fits(Logger log, String channel, byte[] payload, int limit) {
        if (payload.length <= limit) return true;
        log.warning("Not sending " + channel + ": payload is " + payload.length
                + " bytes, over the " + limit + " byte plugin-message limit");
        return false;
    }

    /**
     * Hands {@code json} as UTF-8 to {@code sender} if it fits {@code limit}. False means nothing was sent
     * (and the warning is logged), so the caller falls back. Channels take {@code limit} as a constructor
     * argument defaulting to {@link Messenger#MAX_MESSAGE_SIZE}, which lets a test overflow it cheaply.
     */
    public static boolean send(Logger log, String channel, String json, int limit, Consumer<byte[]> sender) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (!fits(log, channel, bytes, limit)) return false;
        sender.accept(bytes);
        return true;
    }
}
