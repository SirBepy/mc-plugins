package dev.sirbepy.mc.almanac.gui;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.core.gui.PluginMessages;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.Messenger;

import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.logging.Logger;

/**
 * The {@code almanac:ui} plugin channel to the Claude SMP tree mod (treemod/), server to client only:
 * the Almanac screen is read-only, so nothing is registered for the other direction. A player whose
 * client registers the channel gets {@code /almanac} as the mod's screen; everyone else keeps the chest
 * menu, since {@link #supports} gates on channel registration alone, the same gate as {@code guild:ui}.
 * The payload is one UTF-8 JSON object with no length prefix (see {@link AlmanacSnapshot}).
 */
public final class AlmanacChannel {

    public static final String CHANNEL = "almanac:ui";

    private static final Logger LOG = Logger.getLogger("almanac.ui");

    private final AlmanacService service;
    private final Predicate<Player> supports;
    private final BiConsumer<Player, byte[]> sender;
    private final int maxBytes;

    /** {@code supports} and {@code sender} are the player's channel list and sendPluginMessage; tests pass fakes. */
    public AlmanacChannel(AlmanacService service, Predicate<Player> supports, BiConsumer<Player, byte[]> sender) {
        this(service, supports, sender, Messenger.MAX_MESSAGE_SIZE);
    }

    /** {@code maxBytes} stands in for Paper's outgoing limit so a test can overflow it without a megabyte catalog. */
    public AlmanacChannel(AlmanacService service, Predicate<Player> supports, BiConsumer<Player, byte[]> sender,
                          int maxBytes) {
        this.service = service;
        this.supports = supports;
        this.sender = sender;
        this.maxBytes = maxBytes;
    }

    /** The real channel: registers the outgoing direction with the server's messenger. */
    public static AlmanacChannel register(Plugin plugin, AlmanacService service) {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        return new AlmanacChannel(service, p -> p.getListeningPluginChannels().contains(CHANNEL),
                (p, bytes) -> p.sendPluginMessage(plugin, CHANNEL, bytes));
    }

    public boolean supports(Player player) {
        return supports.test(player);
    }

    /** Whether the snapshot went out; false means it was too large and the caller must open the chest menu. */
    public boolean send(Player player) {
        String json = AlmanacSnapshot.build(service.catalog(), service.collection(player.getUniqueId())).toString();
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (!PluginMessages.fits(LOG, CHANNEL, bytes, maxBytes)) return false;
        sender.accept(player, bytes);
        return true;
    }
}
