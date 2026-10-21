package dev.sirbepy.mc.almanac.api;

import dev.sirbepy.mc.almanac.AlmanacService;

import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

import java.util.UUID;

public final class ServiceAlmanacApi implements AlmanacApi {

    private final AlmanacService service;

    /** Publishes the API for other plugins (Market reads it for Merchant's Eye). */
    public static void register(ServicesManager services, Plugin owner, AlmanacService service) {
        services.register(AlmanacApi.class, new ServiceAlmanacApi(service), owner, ServicePriority.Normal);
    }

    public ServiceAlmanacApi(AlmanacService service) {
        this.service = service;
    }

    @Override
    public boolean hasSet(UUID player, String setId) {
        return service.hasSet(player, setId);
    }

    @Override
    public double merchantBonus(UUID player) {
        return service.merchantBonus(player);
    }
}
