package dev.sirbepy.mc.market;

import dev.sirbepy.mc.almanac.api.AlmanacApi;
import org.bukkit.Server;

import java.util.UUID;

/**
 * The only class that names the Almanac's API. Almanac is a softdepend, so this is touched only after
 * an isPluginEnabled check; elsewhere the JVM would throw NoClassDefFoundError on a server without it.
 */
final class AlmanacBonus {

    private AlmanacBonus() {
    }

    /** Merchant's Eye's share of extra coins for the player, 0 when the Almanac is absent. */
    static double merchant(Server server, UUID player) {
        if (!server.getPluginManager().isPluginEnabled("Almanac")) {
            return 0;
        }
        AlmanacApi api = server.getServicesManager().load(AlmanacApi.class);
        return api == null ? 0 : api.merchantBonus(player);
    }
}
