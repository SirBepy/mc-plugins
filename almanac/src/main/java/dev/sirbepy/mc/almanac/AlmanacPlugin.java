package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.api.ServiceAlmanacApi;
import dev.sirbepy.mc.almanac.command.AlmanacCommand;
import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.gui.AlmanacChannel;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.gui.PrestigeMenus;
import dev.sirbepy.mc.almanac.listener.PetSkinListener;
import dev.sirbepy.mc.almanac.pet.PetSkins;
import dev.sirbepy.mc.almanac.reward.AuraService;
import dev.sirbepy.mc.almanac.listener.AnimalListener;
import dev.sirbepy.mc.almanac.listener.BreedingListener;
import dev.sirbepy.mc.almanac.listener.FishingListener;
import dev.sirbepy.mc.almanac.listener.HarvestListener;
import dev.sirbepy.mc.almanac.listener.GoldenEggListener;
import dev.sirbepy.mc.almanac.listener.JoinListener;
import dev.sirbepy.mc.almanac.listener.MonumentListener;
import dev.sirbepy.mc.almanac.listener.ShearListener;
import dev.sirbepy.mc.almanac.listener.ShinyListener;
import dev.sirbepy.mc.almanac.listener.SessionListener;
import dev.sirbepy.mc.almanac.listener.TradeListener;
import dev.sirbepy.mc.almanac.trade.TradeLedger;
import dev.sirbepy.mc.almanac.trade.TradeManager;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.reward.EggMarket;
import dev.sirbepy.mc.almanac.reward.GooseKeeper;
import dev.sirbepy.mc.almanac.reward.NamesTitleSink;
import dev.sirbepy.mc.almanac.reward.RewardClaims;
import dev.sirbepy.mc.almanac.reward.TitleService;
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
    private TradeManager trades;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "sets.yml").exists()) {
            saveResource("sets.yml", false);
        }
        AlmanacStore store = new AlmanacStore(new File(getDataFolder(), "players"), getLogger());
        service = new AlmanacService(startupCatalog(), new AlmanacConfig(getConfig(), getLogger()), store);
        Random random = new Random();
        DropEngine engine = new DropEngine(service, random, System::currentTimeMillis);
        Announcer announcer = new Announcer(service);
        AlmanacMenus menus = new AlmanacMenus(service);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new MenuListener(), this);
        pm.registerEvents(new HarvestListener(service, engine, announcer, random), this);
        pm.registerEvents(new FishingListener(service, engine, announcer), this);
        pm.registerEvents(new BreedingListener(engine, announcer), this);
        AuraService auras = new AuraService(service);
        pm.registerEvents(new SessionListener(store, engine, auras), this);

        GooseKeeper geese = new GooseKeeper(service, System::currentTimeMillis);
        ShinyListener shinies = new ShinyListener(service, random);
        TitleService titles = new TitleService(service);
        if (pm.isPluginEnabled("Names")) {
            titles.attach(NamesTitleSink.load(getServer()));
        }
        trades = new TradeManager(service, new TradeLedger(new File(getDataFolder(), "trades.yml"), getLogger()), announcer,
                System::currentTimeMillis, TradeManager::addressOf);
        // An admin edit of an offline player changes their file only: there is no name tag or aura to update.
        service.onChange(id -> {
            if (getServer().getPlayer(id) != null) {
                titles.refresh(id);
            }
            trades.onCollectionChanged(id);
        });
        service.onBlessing((id, blessing) -> {
            var online = getServer().getPlayer(id);
            if (online != null) {
                titles.refresh(id);
                auras.refresh(id);
                announcer.blessing(online, blessing);
            }
        });
        PetSkins petSkins = new PetSkins(service);
        PrestigeMenus prestige = new PrestigeMenus(titles, auras, petSkins, announcer, () -> menus);
        menus.prestige(prestige);
        menus.channel(AlmanacChannel.register(this, service));
        pm.registerEvents(new PetSkinListener(petSkins, announcer), this);
        pm.registerEvents(new TradeListener(trades), this);
        getServer().getScheduler().runTaskTimer(this, trades::tick, 20L, 20L);
        pm.registerEvents(shinies, this);
        pm.registerEvents(new AnimalListener(geese, shinies), this);
        pm.registerEvents(new ShearListener(service), this);
        pm.registerEvents(new MonumentListener(announcer), this);
        pm.registerEvents(new GoldenEggListener(), this);
        pm.registerEvents(new JoinListener(service, titles, auras, announcer), this);
        // Chunks loaded before this plugin enabled (the spawn area) never fire EntitiesLoadEvent for us.
        getServer().getWorlds().forEach(world -> {
            geese.onLoad(world.getEntities());
            shinies.onLoad(world.getEntities());
        });
        getServer().getOnlinePlayers().forEach(player -> {
            titles.refresh(player.getUniqueId());
            auras.refresh(player.getUniqueId());
        });
        getServer().getScheduler().runTaskTimer(this, auras::tick, 100L, service.config().auraIntervalTicks());
        getServer().getScheduler().runTaskTimer(this, () -> {
            geese.tick();
            shinies.tick();
        }, 100L, service.config().sparkleIntervalTicks());

        ServiceAlmanacApi.register(getServer().getServicesManager(), this, service);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> new AlmanacCommand(service, menus, prestige, announcer,
                        new RewardClaims(service, geese), new EggMarket(service, System::currentTimeMillis), trades, this::reload).registerInto(event.registrar()));
    }

    @Override
    public void onDisable() {
        if (trades != null) {
            trades.cancelAll();
        }
        if (service != null) {
            service.store().saveAll();
        }
    }

    /** At startup a bad sets.yml leaves an empty Almanac (there is nothing older to keep) and says so loudly. */
    private Catalog startupCatalog() {
        try {
            return Reloader.readCatalog(getDataFolder(), getLogger());
        } catch (IOException e) {
            getLogger().severe("sets.yml is unusable, the Almanac is empty until it is fixed: " + e.getMessage());
            return Catalog.parse(new YamlConfiguration(), getLogger());
        }
    }

    private String reload() {
        String failure = new Reloader(getDataFolder(), getLogger(), service, trades).reload();
        if (failure == null) {
            reloadConfig();
        }
        return failure;
    }
}
