package dev.sirbepy.mc.minibosses.tyrant.attack;

import dev.sirbepy.mc.core.dragon.DragonFighters;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.GuardianRuntime;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.hof.HallOfFame;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigDefinition;
import dev.sirbepy.mc.minibosses.tyrant.AshenCore;
import dev.sirbepy.mc.minibosses.tyrant.TyrantFight;
import dev.sirbepy.mc.minibosses.tyrant.TyrantLoot;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

/**
 * The real Ashen Tyrant fight (the shipped Guardian file, the rig, the runtime) over a flat mock
 * world, with Alice standing 5 blocks in front of a boss that rose at the origin and faces +Z. The
 * fight area is the default 30 block square around the boss. Particles and sounds go to a recorder,
 * and "on the ground" is true unless a test adds the player to {@link #airborne}.
 */
public abstract class TyrantKitTestBase {

    protected static final Logger LOG = Logger.getLogger("minibosses-test");
    protected static final String ID = TyrantFight.GUARDIAN_ID;
    /** The boss's attack damage when MockBukkit's Wither Skeleton has no attribute for it. */
    protected static final double BASE = TyrantTuning.FALLBACK_BASE_DAMAGE;

    protected static final CinderCleave CLEAVE = new CinderCleave();

    protected ServerMock server;
    protected PluginMock plugin;
    protected WorldMock world;
    protected PlayerMock alice;
    protected GuardianRuntime runtime;
    protected TyrantFight fight;
    protected RigDefinition def;
    protected final RecordingEffects effects = new RecordingEffects();
    protected final Set<UUID> airborne = new HashSet<>();
    protected final Set<UUID> bedrock = new HashSet<>();
    protected final AtomicLong clock = new AtomicLong(1_000_000);

    @BeforeEach
    protected void setUpKit(@TempDir Path dir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        alice.setGameMode(GameMode.SURVIVAL);
        alice.teleport(at(0, 64, 5));

        Path guardiansDir = dir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/guardians/" + ID + ".yml"))) {
            Files.copy(in, guardiansDir.resolve(ID + ".yml"));
        }
        GuardianRegistry guardians = new GuardianRegistry(guardiansDir.toFile(), LOG);
        guardians.load();
        ArenaRegistry arenas = new ArenaRegistry(dir.toFile(), LOG, guardians);
        runtime = new GuardianRuntime(plugin, () -> new Random(1), effects, player -> !airborne.contains(player.getUniqueId()));
        server.getPluginManager().registerEvents(runtime, plugin);
        fight = new TyrantFight(plugin, guardians, new DragonFighters(new NamespacedKey("test", "tyrant-fighters"), clock::get),
                new TyrantLoot(new AshenCore(plugin), new RelicRanks(plugin), new Sigils(plugin)), new HallOfFame(dir.toFile(), LOG), LOG, runtime, arenas, bedrock::contains);
        server.getPluginManager().registerEvents(fight, plugin);
        def = RigDefinition.load(ID, LOG).orElseThrow();
    }

    @AfterEach
    protected void tearDownKit() {
        MockBukkit.unmock();
    }

    protected Location at(double x, double y, double z) {
        return new Location(world, x, y, z);
    }

    protected PlayerMock player(String name, double x, double y, double z) {
        PlayerMock player = server.addPlayer(name);
        player.setGameMode(GameMode.SURVIVAL);
        player.teleport(at(x, y, z));
        return player;
    }

    protected LivingEntity spawn(Tier tier) {
        return fight.spawn(at(0, 64, 0), tier).orElseThrow();
    }

    protected FightContext ctx(LivingEntity boss) {
        return runtime.get(boss.getUniqueId()).orElseThrow().context();
    }

    protected RigBody body(LivingEntity boss) {
        return (RigBody) ctx(boss).animator();
    }

    /** Removes the fight and everything in the world but the players, so a test can spawn another boss. */
    protected void clearWorld() {
        runtime.shutdown();
        world.getEntities().stream().filter(e -> !(e instanceof PlayerMock)).forEach(Entity::remove);
        effects.clear();
    }

    /** Ticks {@code attack} until it finishes; the number of ticks that took, or -1 if it outlasts {@code max}. */
    protected static int run(RunningAttack attack, int max) {
        for (int i = 1; i <= max; i++) {
            if (attack.tick()) {
                return i;
            }
        }
        return -1;
    }

    /** Ticks {@code attack} until {@code condition} holds; the tick number it first held on, or -1. */
    protected static int runUntil(RunningAttack attack, BooleanSupplier condition, int max) {
        for (int i = 1; i <= max; i++) {
            attack.tick();
            if (condition.getAsBoolean()) {
                return i;
            }
        }
        return -1;
    }

    /** A player who survives every hit of a Mythic attack, so a test can read each one off the health bar. */
    protected static void tough(PlayerMock player) {
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(400.0);
        player.setHealth(400.0);
    }

    /** Where {@code particle} was drawn, in the order it was drawn. */
    protected List<RecordingEffects.Mote> motes(Particle particle) {
        return effects.particles.stream().filter(m -> m.particle() == particle).toList();
    }

    /** Horizontal distance from {@code mote} to the point {@code x, z}. */
    protected static double flatDistance(RecordingEffects.Mote mote, double x, double z) {
        return Math.hypot(mote.x() - x, mote.z() - z);
    }

    protected boolean isHeld(LivingEntity boss) {
        return effects.held.contains(boss.getUniqueId());
    }

    protected void tickRuntime(int ticks) {
        for (int i = 0; i < ticks; i++) {
            runtime.tick();
        }
    }
}
