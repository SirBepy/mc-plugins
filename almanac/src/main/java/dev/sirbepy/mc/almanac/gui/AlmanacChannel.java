package dev.sirbepy.mc.almanac.gui;

import dev.sirbepy.mc.almanac.AlmanacService;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * The {@code almanac:ui} plugin channel to the Claude SMP tree mod (treemod/), server to client only:
 * the Almanac screen is read-only, so nothing is registered for the other direction. A player whose
 * client registers the channel gets {@code /almanac} as the mod's screen; everyone else keeps the chest
 * menu, since {@link #supports} gates on channel registration alone, the same gate as {@code guild:ui}.
 * The payload is one UTF-8 JSON object with no length prefix (see {@link AlmanacSnapshot}).
 */
public final class AlmanacChannel {

    public static final String CHANNEL = "almanac:ui";

    private final AlmanacService service;
    private final Predicate<Player> supports;
    private final BiConsumer<Player, byte[]> sender;

    /** {@code supports} and {@code sender} are the player's channel list and sendPluginMessage; tests pass fakes. */
    public AlmanacChannel(AlmanacService service, Predicate<Player> supports, BiConsumer<Player, byte[]> sender) {
        this.service = service;
        this.supports = supports;
        this.sender = sender;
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

    public void send(Player player) {
        String json = AlmanacSnapshot.build(service.catalog(), service.collection(player.getUniqueId())).toString();
        sender.accept(player, json.getBytes(StandardCharsets.UTF_8));
    }
}
