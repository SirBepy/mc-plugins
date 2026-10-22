package dev.sirbepy.mc.minibosses.sovereign.attack;

import dev.sirbepy.mc.core.dragon.DragonFighters;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.engine.FightContext;
import dev.sirbepy.mc.minibosses.engine.GuardianRuntime;
import dev.sirbepy.mc.minibosses.engine.RunningAttack;
import dev.sirbepy.mc.minibosses.hof.HallOfFame;
import dev.sirbepy.mc.minibosses.kit.RecordingEffects;
import dev.sirbepy.mc.minibosses.kit.RecordingMobGoals;
import dev.sirbepy.mc.minibosses.kit.ScriptedTeleport;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import dev.sirbepy.mc.minibosses.rig.RigBody;
import dev.sirbepy.mc.minibosses.rig.RigDefinition;
import dev.sirbepy.mc.minibosses.sovereign.HollowCrown;
import dev.sirbepy.mc.minibosses.sovereign.SovereignFight;
import dev.sirbepy.mc.minibosses.sovereign.SovereignLoot;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

/**
 * The real Void Sovereign fight (the shipped Guardian file, the rig, the runtime) over a mock world with
 * an End-stone floor, with Alice standing 5 blocks in front of a boss that rose at the origin and faces
 * +Z. The fight area is the default 30 block square around the boss. Particles and sounds go to a
 * recorder, "on the ground" is true unless a test adds the player to {@link #airborne}, and the random
 * source is {@link #rng} so a test can pin the coin flips. The floor is real blocks: the Sovereign never
 * puts anything over a void, so a floor the test did not lay would leave nothing to stand on.
 */
public abstract class SovereignKitTestBase {

    protected static final Logger LOG = Logger.getLogger("minibosses-test");
    protected static final String ID = SovereignFight.GUARDIAN_ID;
    /** The boss's attack damage when MockBukkit's Enderman has no attribute for it. */
    protected static final double BASE = SovereignTuning.FALLBACK_BASE_DAMAGE;
    /** The floor's top surface, and so the height everyone stands at. */
    protected static final int FLOOR_Y = 63;

    protected static final VoidMark MARK = new VoidMark();
    protected static final RiftCollapse COLLAPSE = new RiftCollapse();

    protected ServerMock server;
    protected PluginMock plugin;
    protected WorldMock world;
    protected PlayerMock alice;
    protected GuardianRuntime runtime;
    protected SovereignFight fight;
    protected RigDefinition def;
    protected final RecordingEffects effects = new RecordingEffects();
    protected final RecordingMobGoals goals = new RecordingMobGoals();
    protected final Set<UUID> airborne = new HashSet<>();
    protected final Set<UUID> bedrock = new HashSet<>();
    protected final AtomicLong clock = new AtomicLong(1_000_000);
    /** What the next fight draws its random numbers from. */
    protected Random rng = new Random(1);

    @BeforeEach
    protected void setUpKit(@TempDir Path dir) throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        floor(-20, 20, -20, 20);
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
        runtime = new GuardianRuntime(plugin, () -> rng, effects, player -> !airborne.contains(player.getUniqueId()));
        server.getPluginManager().registerEvents(runtime, plugin);
        fight = new SovereignFight(plugin, guardians, new DragonFighters(new NamespacedKey("test", "sovereign-fighters"), clock::get),
                new SovereignLoot(new HollowCrown(plugin), new RelicRanks(plugin), new Sigils(plugin)), new HallOfFame(dir.toFile(), LOG), LOG, runtime, arenas,
                bedrock::contains, goals::goals);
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

    /** A solid End-stone floor whose top is at {@link #FLOOR_Y} + 1, over the block columns {@code x1..x2} by {@code z1..z2}. */
    protected void floor(int x1, int x2, int z1, int z2) {
        // The engine never reads ground from a chunk that is not loaded, and MockBukkit loads one only on request.
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) {
            for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) {
                world.loadChunk(cx, cz);
            }
        }
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                world.getBlockAt(x, FLOOR_Y, z).setType(Material.END_STONE);
            }
        }
    }

    /** Takes the floor out of the block columns {@code x1..x2} by {@code z1..z2}: a gap over the void. */
    protected void dig(int x1, int x2, int z1, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                world.getBlockAt(x, FLOOR_Y, z).setType(Material.AIR);
            }
        }
    }

    protected boolean hasFloorUnder(double x, double z) {
        return world.getBlockAt((int) Math.floor(x), FLOOR_Y, (int) Math.floor(z)).getType().isSolid();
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

    /** Moves the boss as the fight's own blink does: the fight's listener cancels every other teleport of it. */
    protected void place(LivingEntity boss, Location to) {
        ScriptedTeleport.run(plugin, boss, () -> boss.teleport(to));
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

    protected static void ticks(RunningAttack attack, int count) {
        for (int i = 0; i < count; i++) {
            attack.tick();
        }
    }

    /** A player who survives every hit of a Mythic attack, so a test can read each one off the health bar. */
    protected static void tough(PlayerMock player) {
        player.getAttribute(Attribute.MAX_HEALTH).setBaseValue(400.0);
        player.setHealth(400.0);
    }

    protected static double lost(PlayerMock player) {
        return player.getAttribute(Attribute.MAX_HEALTH).getValue() - player.getHealth();
    }

    /** Where {@code particle} was drawn, in the order it was drawn. */
    protected List<RecordingEffects.Mote> motes(Particle particle) {
        return effects.particles.stream().filter(m -> m.particle() == particle).toList();
    }

    /** The distinct ground-plane spots {@code particle} was drawn at, as {@code x,z} pairs in the order they first appeared. */
    protected List<double[]> spotsOf(Particle particle) {
        Set<String> seen = new LinkedHashSet<>();
        return motes(particle).stream().filter(m -> seen.add(m.x() + "," + m.z()))
                .map(m -> new double[] {m.x(), m.z()}).toList();
    }

    protected static double flat(double x1, double z1, double x2, double z2) {
        return Math.hypot(x1 - x2, z1 - z2);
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
