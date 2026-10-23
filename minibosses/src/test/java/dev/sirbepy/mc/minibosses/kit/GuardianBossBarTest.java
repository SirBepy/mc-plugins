package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.core.dragon.DragonFighters;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.arena.GuardianTimedOutEvent;
import dev.sirbepy.mc.minibosses.engine.GuardianRuntime;
import dev.sirbepy.mc.minibosses.hof.HallOfFame;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.sentinel.HeartOfTheWild;
import dev.sirbepy.mc.minibosses.sentinel.SentinelFight;
import dev.sirbepy.mc.minibosses.sentinel.SentinelLoot;
import dev.sirbepy.mc.minibosses.sovereign.HollowCrown;
import dev.sirbepy.mc.minibosses.sovereign.SovereignFight;
import dev.sirbepy.mc.minibosses.sovereign.SovereignLoot;
import dev.sirbepy.mc.minibosses.tyrant.AshenCore;
import dev.sirbepy.mc.minibosses.tyrant.TyrantFight;
import dev.sirbepy.mc.minibosses.tyrant.TyrantLoot;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The boss bar of every Guardian goes through {@link BossBars}, so one set of tests runs against all
 * three: a resumed boss gets its bar back, a boss that leaves the world alive leaves none behind, and
 * the arena's hour limit takes the bar off the players.
 */
class GuardianBossBarTest {

    private static final Logger LOG = Logger.getLogger("minibosses-test");
    private static final double MAX_HEALTH = 200.0;

    /** One Guardian: what its bar says, and how to spawn it and read its bar back. */
    enum Kind {
        SENTINEL("overgrown_sentinel", "The Overgrown Sentinel", BarColor.GREEN),
        TYRANT("ashen_tyrant", "The Ashen Tyrant", BarColor.RED),
        SOVEREIGN("void_sovereign", "The Void Sovereign", BarColor.PURPLE);

        final String id;
        final String name;
        final BarColor color;

        Kind(String id, String name, BarColor color) {
            this.id = id;
            this.name = name;
            this.color = color;
        }
    }

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private PlayerMock bob;
    private GuardianRuntime runtime;
    private SentinelFight sentinel;
    private TyrantFight tyrant;
    private SovereignFight sovereign;

    @BeforeEach
    void setUp(@TempDir Path dir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        alice.teleport(new Location(world, 0, 64, 0));
        bob = server.addPlayer("Bob");
        bob.teleport(new Location(world, 500, 64, 0));

        Path guardiansDir = dir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        for (Kind kind : Kind.values()) {
            try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/guardians/" + kind.id + ".yml"))) {
                Files.copy(in, guardiansDir.resolve(kind.id + ".yml"));
            }
        }
        GuardianRegistry guardians = new GuardianRegistry(guardiansDir.toFile(), LOG);
        guardians.load();
        ArenaRegistry arenas = new ArenaRegistry(dir.toFile(), LOG, guardians);
        HallOfFame hallOfFame = new HallOfFame(dir.toFile(), LOG);
        DragonFighters fighters = new DragonFighters(new NamespacedKey("test", "fighters"), () -> 0L);
        runtime = new GuardianRuntime(plugin, () -> new Random(1), new RecordingEffects(), p -> true);
        server.getPluginManager().registerEvents(runtime, plugin);

        RelicRanks ranks = new RelicRanks(plugin);
        Sigils sigils = new Sigils(plugin);
        sentinel = new SentinelFight(plugin, guardians, fighters,
                new SentinelLoot(new HeartOfTheWild(plugin), ranks, sigils), hallOfFame, LOG, runtime, arenas, id -> false);
        tyrant = new TyrantFight(plugin, guardians, fighters,
                new TyrantLoot(new AshenCore(plugin), ranks, sigils), hallOfFame, LOG, runtime, arenas, id -> false);
        sovereign = new SovereignFight(plugin, guardians, fighters,
                new SovereignLoot(new HollowCrown(plugin), ranks, sigils), hallOfFame, LOG, runtime, arenas, id -> false,
                new RecordingMobGoals()::goals);
        for (Listener fight : List.<Listener>of(sentinel, tyrant, sovereign)) {
            server.getPluginManager().registerEvents(fight, plugin);
        }
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private LivingEntity spawn(Kind kind, Tier tier) throws ReflectiveOperationException {
        Location at = new Location(world, 0, 64, 0);
        Optional<LivingEntity> spawned = switch (kind) {
            case SENTINEL -> sentinel.spawn(at, tier);
            case TYRANT -> tyrant.spawn(at, tier);
            case SOVEREIGN -> sovereign.spawn(at, tier);
        };
        LivingEntity boss = spawned.orElseThrow();
        // MockBukkit's mobs lack a max-health attribute that a live one always has.
        MockAttributes.give(boss, Attribute.MAX_HEALTH, MAX_HEALTH);
        return boss;
    }

    private Optional<BossBar> bar(Kind kind, UUID boss) {
        return switch (kind) {
            case SENTINEL -> sentinel.bossBar(boss);
            case TYRANT -> tyrant.bossBar(boss);
            case SOVEREIGN -> sovereign.bossBar(boss);
        };
    }

    private void unload(LivingEntity boss) {
        runtime.onRemoveFromWorld(new EntityRemoveFromWorldEvent(boss, world));
    }

    private void reload(LivingEntity boss) {
        runtime.onEntitiesLoad(new EntitiesLoadEvent(world.getChunkAt(0, 0), List.<Entity>of(boss)));
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aResumedBossGetsItsBarBackTitledAtItsTierFilledToItsHealthAndShownToWhoIsNear(Kind kind) throws ReflectiveOperationException {
        LivingEntity boss = spawn(kind, Tier.HEROIC);
        unload(boss);
        boss.setHealth(MAX_HEALTH / 4);

        reload(boss);

        BossBar bar = bar(kind, boss.getUniqueId()).orElseThrow();
        assertEquals(kind.name + " (Heroic)", bar.getTitle());
        assertEquals(kind.color, bar.getColor());
        assertEquals(0.25, bar.getProgress(), 1e-9, "the bar shows the health the boss has now, not full");
        assertEquals(Set.of(alice), Set.copyOf(bar.getPlayers()), "Alice is near, Bob is not");
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aPlayerWhoComesNearAResumedBossLaterSeesItsBarWithinASecondAndAFarOrOtherWorldOneDoesNot(Kind kind) throws ReflectiveOperationException {
        // Players are placed before the boss exists: a join beside a live bar would add them on the join event.
        alice.teleport(new Location(world, 500, 64, 0));
        PlayerMock near = server.addPlayer("Near");
        near.teleport(new Location(world, 500, 64, 10));
        PlayerMock otherWorld = server.addPlayer("OtherWorld");
        otherWorld.teleport(new Location(server.addSimpleWorld("elsewhere"), 10, 64, 0));
        LivingEntity boss = spawn(kind, Tier.NORMAL);
        unload(boss);
        // A restart resumes the boss with nobody around it.
        reload(boss);
        BossBar bar = bar(kind, boss.getUniqueId()).orElseThrow();
        assertTrue(bar.getPlayers().isEmpty(), "sanity: nobody was near when the bar was built");

        near.teleport(new Location(world, 10, 64, 0));
        for (int tick = 0; tick < 20; tick++) {
            runtime.tick();
        }

        assertEquals(Set.of(near), Set.copyOf(bar.getPlayers()), "only the player within range of the boss, in its world");
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aPlayerWhoLogsInBesideALiveBossGetsItsBarAtOnce(Kind kind) throws ReflectiveOperationException {
        LivingEntity boss = spawn(kind, Tier.NORMAL);
        BossBar bar = bar(kind, boss.getUniqueId()).orElseThrow();

        PlayerMock late = server.addPlayer("Late");

        assertTrue(bar.getPlayers().contains(late));
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aPlayerWhoStepsAwayKeepsTheBarAndAnEndedFightGetsNoneBack(Kind kind) throws ReflectiveOperationException {
        LivingEntity boss = spawn(kind, Tier.NORMAL);
        BossBar bar = bar(kind, boss.getUniqueId()).orElseThrow();
        alice.teleport(new Location(world, 500, 64, 0));
        for (int tick = 0; tick < 20; tick++) {
            runtime.tick();
        }
        assertTrue(bar.getPlayers().contains(alice), "a fighter who steps back keeps the bar");

        unload(boss);
        alice.teleport(new Location(world, 0, 64, 0));
        for (int tick = 0; tick < 20; tick++) {
            runtime.tick();
        }

        assertTrue(bar.getPlayers().isEmpty(), "a fight that ended is not shown again");
        assertTrue(bar(kind, boss.getUniqueId()).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aBossThatLeavesTheWorldAliveLeavesNoBarHoldingItsPlayers(Kind kind) throws ReflectiveOperationException {
        LivingEntity boss = spawn(kind, Tier.NORMAL);
        BossBar bar = bar(kind, boss.getUniqueId()).orElseThrow();
        assertTrue(bar.getPlayers().contains(alice), "sanity: Alice sees the bar during the fight");

        unload(boss);

        assertTrue(bar.getPlayers().isEmpty(), "the bar no longer shows to anyone");
        assertTrue(bar(kind, boss.getUniqueId()).isEmpty(), "and its bookkeeping goes too");
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void theHourLimitTakesTheBarOffEveryPlayer(Kind kind) throws ReflectiveOperationException {
        LivingEntity boss = spawn(kind, Tier.NORMAL);
        BossBar bar = bar(kind, boss.getUniqueId()).orElseThrow();
        assertTrue(bar.getPlayers().contains(alice), "sanity: Alice sees the bar during the fight");

        server.getPluginManager().callEvent(new GuardianTimedOutEvent(kind.id, boss.getUniqueId()));

        assertTrue(bar.getPlayers().isEmpty(), "the bar must not outlive the fight");
        assertTrue(bar(kind, boss.getUniqueId()).isEmpty(), "and its bookkeeping goes too");
    }
}
