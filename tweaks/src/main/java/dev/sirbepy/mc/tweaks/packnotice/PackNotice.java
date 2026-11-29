package dev.sirbepy.mc.tweaks.packnotice;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sirbepy.mc.core.Messages;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Tells a player on an outdated modpack, once per session, with a clickable link to the pack page.
 *
 * <p>The Claude SMP mod (treemod/) says {@code {"op":"hello","mod":"1.0.7","pack":"1.9.7"}} on the
 * {@link #CHANNEL} channel after joining; {@code pack} is the version build.py stamped into the jar
 * and is empty for a dev build. A player without the mod, or on Bedrock, never says anything and is
 * never told anything.
 *
 * <p>A mod older than the handshake cannot say hello, but it does register {@link #OLD_MOD_CHANNEL}
 * (the talent tree's channel), so a player who registers that and stays silent for
 * {@link #HELLO_GRACE_TICKS} is on a pack older than {@link #FIRST_STAMPED_PACK} by construction.
 */
public final class PackNotice implements PluginMessageListener, Listener {

    public static final String CHANNEL = "tweaks:pack";
    static final String OLD_MOD_CHANNEL = "classes:tree";
    /** The first pack whose mod says hello; any mod that stays silent is older than this. */
    static final String FIRST_STAMPED_PACK = "1.9.7";
    /** The mod hello arrives within a tick or two of the join; 10 s covers a slow connection. */
    static final long HELLO_GRACE_TICKS = 200L;
    static final String MESSAGE_KEY = "modpack-outdated";

    private final Plugin plugin;
    private final Messages messages;
    private final Supplier<String> latest;
    private final Supplier<String> url;
    /** Players already told (or already found current) this session, so a repeat hello is silent. */
    private final Set<UUID> handled = ConcurrentHashMap.newKeySet();

    public PackNotice(Plugin plugin, Messages messages, Supplier<String> latest, Supplier<String> url) {
        this.plugin = plugin;
        this.messages = messages;
        this.latest = latest;
        this.url = url;
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel)) return;
        JsonObject hello;
        try {
            JsonElement parsed = JsonParser.parseString(new String(message, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) return;
            hello = parsed.getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        JsonElement op = hello.get("op");
        JsonElement pack = hello.get("pack");
        if (op == null || !op.isJsonPrimitive() || !"hello".equals(op.getAsString())) return;
        if (pack == null || !pack.isJsonPrimitive()) return;
        String version = pack.getAsString();
        // A dev build stamps nothing; not being in a modpack at all is nothing to update.
        if (!PackVersions.valid(version)) {
            handled.add(player.getUniqueId());
            return;
        }
        check(player, version);
    }

    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent event) {
        if (!OLD_MOD_CHANNEL.equals(event.getChannel())) return;
        UUID id = event.getPlayer().getUniqueId();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            // Looked up again so a player who left and rejoined inside the grace gets the live connection.
            Player player = plugin.getServer().getPlayer(id);
            if (player != null && !handled.contains(id)) {
                check(player, "0");
            }
        }, HELLO_GRACE_TICKS);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handled.remove(event.getPlayer().getUniqueId());
    }

    private void check(Player player, String packVersion) {
        String newest = latest.get();
        if (!PackVersions.valid(newest)) return;
        if (!handled.add(player.getUniqueId())) return;
        if (PackVersions.compare(packVersion, newest) >= 0) return;
        // A silent old mod ("0") is only outdated once a pack that says hello exists.
        boolean silentOldMod = packVersion.equals("0");
        if (silentOldMod && PackVersions.compare(newest, FIRST_STAMPED_PACK) < 0) return;
        messages.send(player, MESSAGE_KEY, Map.of(
                "yours", silentOldMod ? "an old version" : packVersion,
                "latest", newest,
                "url", url.get()));
    }
}
