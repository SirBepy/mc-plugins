package dev.sirbepy.mc.minibosses.summon;

import dev.sirbepy.mc.core.gui.Menu;
import dev.sirbepy.mc.minibosses.arena.Arena;
import dev.sirbepy.mc.minibosses.arena.ArenaFights;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.arena.SummonGate;
import dev.sirbepy.mc.minibosses.progress.GuardianKills;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The summon flow all three Discovery listeners share, driven through a stand-in item and spawner so
 * it is pinned once rather than per Guardian: the order of checks, that nothing is spent unless a
 * boss actually rose, and the refusal messages. The spend is read from the player's inventory, never
 * from a stack held by the test, because MockBukkit's {@code getItemInMainHand()} is a copy.
 */
class GuardianSummonerTest {

    private static final String ID = "overgrown_sentinel";
    private static final long WINDOW = 30 * 60_000L;

    private ServerMock server;
    private WorldMock world;
    private PlayerMock alice;
    private ArenaRegistry arenas;
    private SummonCooldown cooldown;
    private GuardianSummoner summoner;
    private final AtomicLong clock = new AtomicLong(0);
    private final List<Tier> spawnedTiers = new ArrayList<>();
    private boolean spawnWorks = true;
    private final List<LogRecord> warnings = new ArrayList<>();

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        server = MockBukkit.mock();
        PluginMock plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        Path guardiansDir = tempDir.resolve("guardians");
        Files.createDirectories(guardiansDir);
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/guardians/overgrown_sentinel.yml"))) {
            Files.copy(in, guardiansDir.resolve("overgrown_sentinel.yml"));
        }
        Logger log = Logger.getLogger("summoner-test");
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(record);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        GuardianRegistry guardians = new GuardianRegistry(guardiansDir.toFile(), log);
        guardians.load();
        TierPicker picker = new TierPicker(guardians, new GuardianKills(tempDir.toFile(), log));
        arenas = new ArenaRegistry(tempDir.toFile(), log, guardians);
        SummonGate gate = new SummonGate(arenas, new ArenaFights(plugin, arenas, clock::get));
        cooldown = new SummonCooldown(WINDOW, clock::get);
        summoner = new GuardianSummoner(ID, NamedTextColor.GREEN, item -> item != null && item.getType() == Material.OAK_SAPLING,
                picker, gate, cooldown, this::spawn, new GuardianSummoner.Messages(
                        "wrong place", "not ready", "Resting.", "It rises!"), log);
        alice.teleport(new Location(world, 5, 64, 5));
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private Optional<LivingEntity> spawn(Location at, Tier tier) {
        if (!spawnWorks) {
            return Optional.empty();
        }
        spawnedTiers.add(tier);
        return Optional.of((LivingEntity) world.spawnEntity(at, EntityType.RAVAGER));
    }

    private void hold(int amount) {
        alice.getInventory().setItemInMainHand(new ItemStack(Material.OAK_SAPLING, amount));
    }

    private void hold() {
        hold(1);
    }

    private int held() {
        return SummonItemSupport.heldAmount(alice);
    }

    /** True if any message still queued for Alice contains {@code fragment}; drains the queue. */
    private boolean saidSomething(String fragment) {
        String line;
        boolean found = false;
        while ((line = nextMessage(alice)) != null) {
            found |= line.contains(fragment);
        }
        return found;
    }

    private boolean menuOpen() {
        var top = alice.getOpenInventory().getTopInventory();
        return top != null && top.getHolder() instanceof Menu;
    }

    private static String nextMessage(PlayerMock player) {
        var message = player.nextComponentMessage();
        return message == null ? null : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(message);
    }

    @Test
    void aSummonStartsTheCooldownAndAnnouncesTheRise() {
        hold(3);

        assertTrue(summoner.summon(alice, Tier.NORMAL));

        assertEquals(List.of(Tier.NORMAL), spawnedTiers);
        assertEquals(2, held(), "one item is spent from the stack the player really holds");
        assertTrue(cooldown.remainingMillis(alice.getUniqueId()) > 0, "and the cooldown has started");
        assertTrue(saidSomething("It rises!"));
    }

    @Test
    void theLastItemOfAStackIsSpentAndTheHandIsLeftEmpty() {
        hold(1);

        assertTrue(summoner.summon(alice, Tier.NORMAL));

        assertEquals(0, held());
    }

    @Test
    void aFailedSpawnKeepsTheItemAndTheCooldownAndTellsThePlayer() {
        hold();
        spawnWorks = false;

        assertFalse(summoner.summon(alice, Tier.NORMAL));

        assertEquals(1, held(), "a Guardian that never rose must not cost the item");
        assertEquals(0, cooldown.remainingMillis(alice.getUniqueId()), "nor start the 30 minute cooldown");
        assertTrue(saidSomething("Nothing answers"), "the player is told it failed");
        assertFalse(saidSomething("It rises!"));
        assertEquals(1, warnings.size(), "an admin gets a trace of the failure");
        assertTrue(warnings.get(0).getMessage().contains(ID), "naming the Guardian that did not load");

        spawnWorks = true;
        assertTrue(summoner.summon(alice, Tier.NORMAL), "the very same item still works once the Guardian loads");
        assertEquals(0, held());
    }

    @Test
    void aSummonWithTheItemGoneFromTheMainHandDoesNothing() {
        alice.getInventory().setItemInMainHand(new ItemStack(Material.STICK));

        assertFalse(summoner.summon(alice, Tier.NORMAL));

        assertTrue(spawnedTiers.isEmpty());
        assertEquals(0, cooldown.remainingMillis(alice.getUniqueId()));
    }

    @Test
    void aLockedTierIsRefusedEvenIfTheClickIsForged() {
        hold();

        assertFalse(summoner.summon(alice, Tier.MYTHIC));

        assertTrue(spawnedTiers.isEmpty());
        assertEquals(1, held());
    }

    @Test
    void theCooldownRefusesARepeatAndSaysHowLongIsLeft() {
        hold();
        assertTrue(summoner.summon(alice, Tier.NORMAL));
        saidSomething("It rises!");
        hold();

        assertFalse(summoner.summon(alice, Tier.NORMAL));

        assertEquals(1, held());
        assertEquals(1, spawnedTiers.size());
        assertTrue(saidSomething("Resting. Try again in about"));

        clock.addAndGet(WINDOW + 1);
        assertTrue(summoner.summon(alice, Tier.NORMAL), "off cooldown again");
    }

    @Test
    void outsideItsArenaTheSummonIsRefusedWithTheGuardiansOwnHint() {
        arenas.set(Arena.ofCorners(ID, world, 100, 64, 100, 120, 80, 120));
        hold();

        assertFalse(summoner.summon(alice, Tier.NORMAL));

        assertEquals(1, held());
        assertTrue(saidSomething("wrong place"));
    }

    @Test
    void openingThePickerSpendsNothingAndPicksSummonThroughTheSameChecks() {
        hold();

        summoner.open(alice);

        assertTrue(menuOpen());
        assertEquals(1, held(), "opening the picker is free");
        assertTrue(spawnedTiers.isEmpty());
    }

    @Test
    void thePickerDoesNotOpenOnCooldownOrOutsideTheArena() {
        hold();
        cooldown.tryConsume(alice.getUniqueId());

        summoner.open(alice);
        assertFalse(menuOpen(), "on cooldown");
        assertTrue(saidSomething("Resting."));

        clock.addAndGet(WINDOW + 1);
        arenas.set(Arena.ofCorners(ID, world, 100, 64, 100, 120, 80, 120));
        summoner.open(alice);
        assertFalse(menuOpen(), "outside the arena");
        assertTrue(saidSomething("wrong place"));
    }

    @Test
    void theCooldownIsPerPlayer() {
        PlayerMock bob = server.addPlayer("Bob");
        cooldown.tryConsume(alice.getUniqueId());

        assertEquals(0, cooldown.remainingMillis(bob.getUniqueId()));
        assertTrue(cooldown.tryConsume(bob.getUniqueId()));
        assertFalse(cooldown.tryConsume(alice.getUniqueId()), "still inside Alice's window");
        assertEquals(WINDOW, cooldown.remainingMillis(alice.getUniqueId()));
    }
}
