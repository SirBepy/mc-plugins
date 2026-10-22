package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.PieceSet;
import dev.sirbepy.mc.almanac.model.Tier;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.gui.PrestigeMenus;
import dev.sirbepy.mc.almanac.pet.PetSkins;
import dev.sirbepy.mc.almanac.reward.Aura;
import dev.sirbepy.mc.almanac.reward.AuraService;
import dev.sirbepy.mc.almanac.reward.EggMarket;
import dev.sirbepy.mc.almanac.reward.GooseKeeper;
import dev.sirbepy.mc.almanac.reward.RewardClaims;
import dev.sirbepy.mc.almanac.reward.TitleService;
import dev.sirbepy.mc.almanac.trade.TradeLedger;
import dev.sirbepy.mc.almanac.trade.TradeManager;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.logging.Logger;

/** A mocked server with the real shipped config and sets.yml, a scripted dice roll and a fixed clock. */
public abstract class AlmanacTestBase {

    @TempDir
    protected Path dataDir;

    protected ServerMock server;
    protected WorldMock world;
    protected PlayerMock alice;
    protected ScriptedRandom dice;
    protected long now = 1_000_000;
    protected Catalog catalog;
    protected AlmanacConfig config;
    protected AlmanacStore store;
    protected AlmanacService service;
    protected DropEngine engine;
    protected Announcer announcer;
    protected GooseKeeper geese;
    protected RewardClaims claims;
    protected EggMarket eggs;
    protected TitleService titles;
    protected AuraService auras;
    protected PetSkins pets;
    protected AlmanacMenus menus;
    protected PrestigeMenus prestige;
    protected TradeLedger ledger;
    protected TradeManager trades;
    /** Player name to the IP the trade rules see; a name not listed has no known address. */
    protected final java.util.Map<String, String> addresses = new java.util.HashMap<>();
    /** Every goose and egg the keeper asked to keep from despawning. */
    protected final List<org.bukkit.entity.Entity> pinned = new ArrayList<>();
    /** Every aura puff the tick task asked for, as "player:aura". */
    protected final List<String> puffs = new ArrayList<>();
    /** Every title tag shown or hidden through the sink, as "name" or "-". */
    protected final List<String> shownTitles = new ArrayList<>();

    @BeforeEach
    void setUpAlmanac() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        alice.teleport(new Location(world, 0, 64, 0));
        dice = new ScriptedRandom();
        catalog = Catalog.parse(resource("sets.yml"), Logger.getLogger("almanac-test"));
        config = new AlmanacConfig(resource("config.yml"));
        store = new AlmanacStore(new File(dataDir.toFile(), "players"), Logger.getLogger("almanac-test"));
        service = new AlmanacService(catalog, config, store);
        engine = new DropEngine(service, dice, () -> now);
        announcer = new Announcer(service);
        // MockBukkit implements neither setRemoveWhenFarAway nor setUnlimitedLifetime, which skipped every goose test.
        geese = new GooseKeeper(service, () -> now, pinned::add);
        claims = new RewardClaims(service, geese);
        eggs = new EggMarket(service, () -> now);
        titles = new TitleService(service);
        titles.attach(new TitleService.Sink() {
            @Override
            public void show(java.util.UUID player, net.kyori.adventure.text.Component tag) {
                shownTitles.add(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(tag).trim());
            }

            @Override
            public void hide(java.util.UUID player) {
                shownTitles.add("-");
            }
        });
        auras = new AuraService(service, (player, aura) -> puffs.add(player.getName() + ":" + aura.id()));
        pets = new PetSkins(service);
        menus = new AlmanacMenus(service);
        prestige = new PrestigeMenus(titles, auras, pets, announcer, () -> menus);
        menus.prestige(prestige);
        ledger = new TradeLedger(new File(dataDir.toFile(), "trades.yml"), Logger.getLogger("almanac-test"));
        trades = new TradeManager(service, ledger, announcer, () -> now, player -> addresses.get(player.getName()));
        service.onChange(trades::onCollectionChanged);
        service.onBlessing((id, blessing) -> {
            titles.refresh(id);
            auras.refresh(id);
        });
    }

    @AfterEach
    void tearDownAlmanac() {
        MockBukkit.unmock();
    }

    protected static YamlConfiguration resource(String name) {
        var stream = AlmanacTestBase.class.getClassLoader().getResourceAsStream(name);
        return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    protected PieceSet set(String id) {
        return catalog.set(id).orElseThrow();
    }

    protected Piece piece(String id) {
        return catalog.piece(id).orElseThrow();
    }

    protected void giveSet(PlayerMock player, String setId) {
        set(setId).pieces().forEach(piece -> service.grant(player.getUniqueId(), piece));
    }

    protected boolean owns(PlayerMock player, String pieceId) {
        return service.collection(player.getUniqueId()).owns(pieceId);
    }

    protected int totalOwned(PlayerMock player) {
        return service.collection(player.getUniqueId()).counts().values().stream().mapToInt(Integer::intValue).sum();
    }

    /** The first piece of the category and tier, in sets.yml order. */
    protected Piece first(Category category, Tier tier) {
        return catalog.piecesOf(category, tier).get(0);
    }

    /**
     * Dice that return what a test queued and otherwise a high value (nothing drops, no bias, no bonus),
     * so each test states only the rolls it cares about.
     */
    protected static final class ScriptedRandom extends Random {
        private final Deque<Double> doubles = new ArrayDeque<>();
        private final Deque<Integer> ints = new ArrayDeque<>();

        public void queueDoubles(double... values) {
            for (double value : values) {
                doubles.add(value);
            }
        }

        public void queueInts(int... values) {
            for (int value : values) {
                ints.add(value);
            }
        }

        @Override
        public double nextDouble() {
            return doubles.isEmpty() ? 0.99 : doubles.poll();
        }

        @Override
        public int nextInt(int bound) {
            return ints.isEmpty() ? 0 : Math.min(ints.poll(), bound - 1);
        }

        public List<Double> leftover() {
            return List.copyOf(doubles);
        }
    }
}
