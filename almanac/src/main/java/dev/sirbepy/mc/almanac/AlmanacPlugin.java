package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.api.ServiceAlmanacApi;
import dev.sirbepy.mc.almanac.command.AlmanacCommand;
import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.listener.BreedingListener;
import dev.sirbepy.mc.almanac.listener.FishingListener;
import dev.sirbepy.mc.almanac.listener.HarvestListener;
import dev.sirbepy.mc.almanac.listener.SessionListener;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.core.YamlFiles;
import dev.sirbepy.mc.core.gui.MenuListener;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Random;

public final class AlmanacPlugin extends JavaPlugin {

    private AlmanacService service;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "sets.yml").exists()) {
            saveResource("sets.yml", false);
        }
        AlmanacStore store = new AlmanacStore(new File(getDataFolder(), "players"), getLogger());
        service = new AlmanacService(loadCatalog(), new AlmanacConfig(getConfig()), store);
        Random random = new Random();
        DropEngine engine = new DropEngine(service, random, System::currentTimeMillis);
        Announcer announcer = new Announcer(service);
        AlmanacMenus menus = new AlmanacMenus(service);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new MenuListener(), this);
        pm.registerEvents(new HarvestListener(service, engine, announcer, random), this);
        pm.registerEvents(new FishingListener(service, engine, announcer), this);
        pm.registerEvents(new BreedingListener(engine, announcer), this);
        pm.registerEvents(new SessionListener(store, engine), this);

        ServiceAlmanacApi.register(getServer().getServicesManager(), this, service);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> new AlmanacCommand(service, menus, announcer, this::reload).registerInto(event.registrar()));
    }

    @Override
    public void onDisable() {
        if (service != null) {
            service.store().saveAll();
        }
    }

    private Catalog loadCatalog() {
        try {
            return Catalog.parse(YamlFiles.load(new File(getDataFolder(), "sets.yml")), getLogger());
        } catch (IOException e) {
            getLogger().severe("sets.yml is unreadable, the Almanac is empty until it is fixed: " + e.getMessage());
            return Catalog.parse(new YamlConfiguration(), getLogger());
        }
    }

    private void reload() {
        reloadConfig();
        service.reload(loadCatalog(), new AlmanacConfig(getConfig()));
    }
}
