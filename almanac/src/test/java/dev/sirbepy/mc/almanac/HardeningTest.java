package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.listener.FishingListener;
import dev.sirbepy.mc.almanac.model.Catalog;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.FishHook;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The phase 4 sweep: reloads that fail, catalogs the menus would clip, listener ordering, change fan-out. */
class HardeningTest extends AlmanacTestBase {

    private static final Logger LOG = Logger.getLogger("almanac-test");

    // ---- reload ----

    private File folder(Path dir, String sets, String config) throws Exception {
        File folder = dir.resolve("Almanac").toFile();
        Files.createDirectories(folder.toPath());
        Files.writeString(new File(folder, "sets.yml").toPath(), sets);
        Files.writeString(new File(folder, "config.yml").toPath(), config);
        return folder;
    }

    private static String shippedSets() throws Exception {
        try (var stream = AlmanacTestBase.class.getClassLoader().getResourceAsStream("sets.yml")) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private static String shippedConfig() throws Exception {
        try (var stream = AlmanacTestBase.class.getClassLoader().getResourceAsStream("config.yml")) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    @Test
    void aReloadWithABrokenSetsFileKeepsThePreviousCatalog() throws Exception {
        File folder = folder(dataDir, "sets: [this is: not valid", shippedConfig());
        String failure = new Reloader(folder, LOG, service, trades).reload();
        assertNotNull(failure);
        assertEquals(catalog, service.catalog());
        assertTrue(service.catalog().pieces().size() > 20, "the collections stay visible");
    }

    @Test
    void aReloadWithNoUsableSetKeepsThePreviousCatalog() throws Exception {
        File folder = folder(dataDir, "sets: {}\n", shippedConfig());
        assertNotNull(new Reloader(folder, LOG, service, trades).reload());
        assertEquals(catalog, service.catalog());
    }

    @Test
    void aReloadWithABrokenConfigKeepsThePreviousSettings() throws Exception {
        File folder = folder(dataDir, shippedSets(), "drops: [oops");
        assertNotNull(new Reloader(folder, LOG, service, trades).reload());
        assertEquals(config, service.config());
        assertEquals(catalog, service.catalog(), "the catalog is not half-applied either");
    }

    @Test
    void aGoodReloadAppliesBothFilesAndCancelsOpenTrades() throws Exception {
        String raised = shippedConfig().replace("cooldown-hours: 24", "cooldown-hours: 48");
        File folder = folder(dataDir, shippedSets(), raised);
        var bob = server.addPlayer("Bob");
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        trades.request(alice, bob);
        trades.request(bob, alice);
        assertNotNull(trades.sessionOf(alice.getUniqueId()));

        assertNull(new Reloader(folder, LOG, service, trades).reload());

        assertEquals(48 * 3_600_000L, service.config().tradeCooldownMillis());
        assertNull(trades.sessionOf(alice.getUniqueId()));
    }

    // ---- menu clipping ----

    @Test
    void aSetWithMoreThanSevenPiecesIsWarnedAbout() {
        YamlConfiguration sets = new YamlConfiguration();
        sets.set("sets.big.category", "farming");
        List<java.util.Map<String, Object>> pieces = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            pieces.add(java.util.Map.of("id", "p" + i, "tier", "common", "icon", "STICK"));
        }
        sets.set("sets.big.pieces", pieces);
        var warnings = Catalog.parse(sets, LOG).layoutWarnings(7, 7, 3);
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("big"));
    }

    @Test
    void theShippedCatalogFitsItsMenus() {
        assertTrue(catalog.layoutWarnings(7, 7, 3).isEmpty());
    }

    @Test
    void moreSetsInACategoryThanItsPageHoldsIsWarnedAbout() {
        YamlConfiguration sets = new YamlConfiguration();
        for (int i = 0; i < 8; i++) {
            sets.set("sets.s" + i + ".category", "fishing");
            sets.set("sets.s" + i + ".pieces", List.of(java.util.Map.of("id", "p" + i, "tier", "common", "icon", "STICK")));
        }
        assertEquals(1, Catalog.parse(sets, LOG).layoutWarnings(7, 7, 3).size());
    }

    // ---- ordering ----

    @Test
    void anglersInstinctScalesTheFinalWaitEvenWhenAnotherPluginSetsItAbsolutely() {
        giveSet(alice, "anglers_instinct");
        Plugin plugin = MockBukkit.createMockPlugin();
        server.getPluginManager().registerEvents(new FishingListener(service, engine, announcer), plugin);
        // A plugin that pins the wait at a fixed value, at the default priority and at a later one.
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler(priority = EventPriority.HIGH)
            public void pin(PlayerFishEvent event) {
                event.getHook().setMinWaitTime(200);
                event.getHook().setMaxWaitTime(400);
            }
        }, MockBukkit.createMockPlugin("Pinner"));
        int[] wait = {100, 600};
        FishHook hook = (FishHook) Proxy.newProxyInstance(FishHook.class.getClassLoader(), new Class<?>[] {FishHook.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMinWaitTime" -> wait[0];
                    case "getMaxWaitTime" -> wait[1];
                    case "setMinWaitTime" -> {
                        wait[0] = (int) args[0];
                        yield null;
                    }
                    case "setMaxWaitTime" -> {
                        wait[1] = (int) args[0];
                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        server.getPluginManager().callEvent(new PlayerFishEvent(alice, null, hook, PlayerFishEvent.State.FISHING));
        assertEquals(170, wait[0]);
        assertEquals(340, wait[1]);
    }

    // ---- change fan-out ----

    @Test
    void everyChangeListenerHearsAChangeNotJustTheLastOne() {
        List<UUID> first = new ArrayList<>();
        List<UUID> second = new ArrayList<>();
        service.onChange(first::add);
        service.onChange(second::add);
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        assertEquals(List.of(alice.getUniqueId()), first);
        assertEquals(List.of(alice.getUniqueId()), second);
    }
}
