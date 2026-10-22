package dev.sirbepy.mc.minibosses.sovereign;

import dev.sirbepy.mc.minibosses.arena.Arena;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.registry.GuardianRegistry;
import dev.sirbepy.mc.minibosses.relic.RelicActiveListener;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Relics;
import dev.sirbepy.mc.minibosses.sentinel.HeartOfTheWild;
import dev.sirbepy.mc.minibosses.sentinel.SentinelFight;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Zombie;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Hollow Crown's sneak + swap-hands active, the Void Step, through the real {@link RelicActiveListener}
 * over a block floor: Alice stands at 0.5, 64, 0.5 on End stone facing +Z, with open ground ahead of her.
 */
class VoidStepTest {

    private static final Logger LOG = Logger.getLogger("minibosses-test");
    /** The floor's top surface is this high, so everyone stands at {@code FLOOR_Y + 1}. */
    private static final int FLOOR_Y = 63;

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private PlayerMock bob;
    private HollowCrown crown;
    private RelicRanks ranks;
    private ArenaRegistry arenas;
    private final AtomicLong clock = new AtomicLong(0);
    private final List<Location[]> steps = new ArrayList<>();

    @BeforeEach
    void setUp(@TempDir Path dir) {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        floor(world, -20, 20, -20, 20);
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        bob.teleport(new Location(world, 6.5, 64, 6.5));

        crown = new HollowCrown(plugin);
        HeartOfTheWild heart = new HeartOfTheWild(plugin);
        ranks = new RelicRanks(plugin);
        Relics relics = new Relics();
        relics.register(SentinelFight.GUARDIAN_ID, Material.HEART_OF_THE_SEA, heart::isHeartOfTheWild);
        relics.register(SovereignFight.GUARDIAN_ID, Material.SHULKER_SHELL, crown::isHollowCrown);
        GuardianRegistry guardians = new GuardianRegistry(dir.resolve("guardians").toFile(), LOG);
        arenas = new ArenaRegistry(dir.toFile(), LOG, guardians);
        VoidStep step = new VoidStep((caster, from, to) -> steps.add(new Location[] {from, to}), arenas);
        server.getPluginManager().registerEvents(new RelicActiveListener(relics, ranks, clock::get, List.of(step)), plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private static void floor(World in, int x1, int x2, int z1, int z2) {
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) {
            for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) {
                in.loadChunk(cx, cz);
            }
        }
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                in.getBlockAt(x, FLOOR_Y, z).setType(Material.END_STONE);
            }
        }
    }

    private void fill(Material type, int x1, int x2, int y1, int y2, int z1, int z2) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    world.getBlockAt(x, y, z).setType(type);
                }
            }
        }
    }

    private void holdCrown(int rank) {
        alice.getInventory().setItemInOffHand(ranks.withRank(crown.create(), rank));
        alice.setSneaking(true);
    }

    private PlayerSwapHandItemsEvent press() {
        PlayerSwapHandItemsEvent event = new PlayerSwapHandItemsEvent(alice,
                alice.getInventory().getItemInOffHand(), alice.getInventory().getItemInMainHand());
        server.getPluginManager().callEvent(event);
        return event;
    }

    private String lastMessage() {
        Component message = alice.nextComponentMessage();
        assertNotNull(message, "expected a chat line");
        return PlainTextComponentSerializer.plainText().serialize(message);
    }

    // --- the step ---

    @Test
    void sneakSwapWithTheCrownBlinksAlongTheLookToRankIsRangeLandsOnGroundAndGivesTwoSecondsOfResistance() {
        holdCrown(1);

        PlayerSwapHandItemsEvent event = press();

        assertTrue(event.isCancelled(), "the swap is cancelled so the crown stays in the off hand");
        assertEquals(0.5, alice.getLocation().getX(), 1e-9);
        assertEquals(7.5, alice.getLocation().getZ(), 1e-9, "seven blocks ahead, at the middle of that block");
        assertEquals(64.0, alice.getLocation().getY(), 1e-9);
        PotionEffect guard = alice.getPotionEffect(PotionEffectType.RESISTANCE);
        assertNotNull(guard, "a moment of Resistance on landing");
        assertEquals(0, guard.getAmplifier(), "Resistance I");
        assertEquals(40, guard.getDuration(), "for two seconds");
        assertEquals(1, steps.size());
        assertEquals(0.5, steps.get(0)[0].getZ(), 1e-9, "the visuals are told where from");
        assertEquals(7.5, steps.get(0)[1].getZ(), 1e-9, "and where to");
    }

    @Test
    void thePassiveStaysAsItWasTheActiveDoesNotReplaceIt() {
        holdCrown(1);

        press();

        assertEquals(Material.SHULKER_SHELL, alice.getInventory().getItemInOffHand().getType(), "the crown stays put");
        assertTrue(crown.isHollowCrown(alice.getInventory().getItemInOffHand()));
        crown.tick(alice);
        assertNotNull(alice.getPotionEffect(PotionEffectType.SLOW_FALLING));
    }

    @Test
    void theLandingKeepsWhereTheWearerWasLookingAndItFollowsTheYaw() {
        alice.teleport(new Location(world, 0.5, 64, 0.5, -90f, 20f)); // yaw -90 faces +X
        holdCrown(1);

        press();

        assertEquals(7.5, alice.getLocation().getX(), 1e-9);
        assertEquals(0.5, alice.getLocation().getZ(), 1e-9);
        assertEquals(-90f, alice.getLocation().getYaw());
        assertEquals(20f, alice.getLocation().getPitch());
    }

    @Test
    void rankIIAndIIIReachNineAndElevenBlocksAndRankVoidStepAtEveryRankIsTheSameItemWithTheSameGuardian() {
        VoidStep step = new VoidStep((caster, from, to) -> {
        }, arenas);
        assertEquals(SovereignFight.GUARDIAN_ID, step.guardianId());
        assertEquals("Void Step", step.name());

        for (int rank = 1; rank <= 3; rank++) {
            alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
            clock.set(rank * 1_000_000L);
            holdCrown(rank);

            press();

            assertEquals(0.5 + new int[] {7, 9, 11}[rank - 1], alice.getLocation().getZ(), 1e-9, "rank " + rank);
        }
    }

    @Test
    void theCooldownIs45Then35Then28SecondsAndTheMessageNamesTheSecondsLeft() {
        VoidStep step = new VoidStep((caster, from, to) -> {
        }, arenas);
        assertEquals(45, step.cooldownSeconds(1));
        assertEquals(35, step.cooldownSeconds(2));
        assertEquals(28, step.cooldownSeconds(3));
        assertEquals(45, step.cooldownSeconds(0), "below rank I reads as rank I");
        assertEquals(28, step.cooldownSeconds(9), "above rank III reads as rank III");

        holdCrown(1);
        press();
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        steps.clear();
        clock.set(20_000);
        PlayerSwapHandItemsEvent second = press();

        assertTrue(second.isCancelled(), "the swap stays cancelled while recharging");
        assertEquals(0.5, alice.getLocation().getZ(), 1e-9, "no second step during the cooldown");
        assertTrue(steps.isEmpty());
        assertEquals("Void Step is recharging: 25s left.", lastMessage());

        clock.set(45_000);
        press();
        assertEquals(7.5, alice.getLocation().getZ(), 1e-9, "off cooldown after the rank I 45 s");
    }

    @Test
    void eachRanksCooldownAppliesInTheListener() {
        int[] seconds = {45, 35, 28};
        for (int rank = 1; rank <= 3; rank++) {
            alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
            clock.set(10_000_000L * rank);
            holdCrown(rank);
            press();
            alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));

            clock.addAndGet(seconds[rank - 1] * 1000L - 1);
            press();
            assertEquals(0.5, alice.getLocation().getZ(), 1e-9, "rank " + rank + " still recharging a millisecond early");
            clock.addAndGet(1);
            press();
            assertTrue(alice.getLocation().getZ() > 5, "rank " + rank + " recharges in " + seconds[rank - 1] + " s");
        }
    }

    @Test
    void theCooldownIsPerPlayer() {
        holdCrown(1);
        press();
        bob.getInventory().setItemInOffHand(crown.create());
        bob.setSneaking(true);
        bob.teleport(new Location(world, -6.5, 64, -6.5, 0f, 0f));

        server.getPluginManager().callEvent(new PlayerSwapHandItemsEvent(bob,
                bob.getInventory().getItemInOffHand(), bob.getInventory().getItemInMainHand()));

        assertEquals(0.5, bob.getLocation().getZ(), 1e-9, "Alice's cooldown is not Bob's: -6.5 plus seven");
    }

    // --- the trigger ---

    @Test
    void notSneakingAndTheCrownInTheMainHandOrNoCrownAtAllDoNothingAndTheSwapIsNotCancelled() {
        alice.getInventory().setItemInOffHand(crown.create());
        alice.setSneaking(false);
        assertFalse(press().isCancelled());

        alice.setSneaking(true);
        alice.getInventory().setItemInOffHand(new ItemStack(Material.AIR));
        alice.getInventory().setItemInMainHand(crown.create());
        assertFalse(press().isCancelled(), "the crown in the main hand only");

        alice.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        alice.getInventory().setItemInOffHand(new ItemStack(Material.SHULKER_SHELL));
        assertFalse(press().isCancelled(), "a vanilla shulker shell");
        alice.getInventory().setItemInOffHand(new HeartOfTheWild(plugin).create());
        assertFalse(press().isCancelled(), "another Guardian's relic has no Void Step");

        assertEquals(0.5, alice.getLocation().getZ(), 1e-9);
        assertTrue(steps.isEmpty());
        assertNull(alice.getPotionEffect(PotionEffectType.RESISTANCE));
    }

    @Test
    void aCrownSavedBeforeRanksExistedStepsAtRankI() {
        alice.getInventory().setItemInOffHand(crown.create());
        assertEquals(1, ranks.rankOf(alice.getInventory().getItemInOffHand()));
        alice.setSneaking(true);

        press();

        assertEquals(7.5, alice.getLocation().getZ(), 1e-9);
    }

    @Test
    void itWorksInAnyWorldNotJustTheEnd() {
        World nether = server.addSimpleWorld("world_nether");
        floor(nether, -20, 20, -20, 20);
        alice.teleport(new Location(nether, 0.5, 64, 0.5, 0f, 0f));
        holdCrown(1);

        assertTrue(press().isCancelled());

        assertEquals(nether, alice.getWorld());
        assertEquals(7.5, alice.getLocation().getZ(), 1e-9);
    }

    @Test
    void itAffectsNoOneButTheWearerNoMobAndNoOtherPlayer() {
        Zombie zombie = world.spawn(new Location(world, 0.5, 64, 4.5), Zombie.class);
        bob.teleport(new Location(world, 0.5, 64, 3.5));
        Location zombieAt = zombie.getLocation();
        Location bobAt = bob.getLocation();
        holdCrown(1);

        press();

        assertEquals(zombieAt, zombie.getLocation(), "a mob in the way is not carried");
        assertEquals(0, zombie.getVelocity().lengthSquared(), 1e-9);
        assertTrue(zombie.getActivePotionEffects().isEmpty());
        assertEquals(bobAt, bob.getLocation());
        assertNull(bob.getPotionEffect(PotionEffectType.RESISTANCE), "nor does a player beside the wearer get the Resistance");
    }

    // --- only where a body could stand ---

    @Test
    void aWallStopsTheStepAndIsNeverPassedNoMatterHowThin() {
        fill(Material.STONE, -2, 2, 64, 65, 4, 4); // one block thick, two high, across the way
        holdCrown(3);

        press();

        assertEquals(3.5, alice.getLocation().getZ(), 1e-9, "in front of the wall, not behind it");
    }

    @Test
    void aWallOnlyAtFeetOrOnlyAtHeadHeightStopsItToo() {
        fill(Material.STONE, -2, 2, 64, 64, 4, 4);
        holdCrown(1);
        press();
        assertEquals(3.5, alice.getLocation().getZ(), 1e-9, "a block at the feet");

        fill(Material.AIR, -2, 2, 64, 64, 4, 4);
        fill(Material.STONE, -2, 2, 65, 65, 4, 4);
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(1_000_000);
        press();
        assertEquals(3.5, alice.getLocation().getZ(), 1e-9, "a block at the head");

        fill(Material.AIR, -2, 2, 65, 65, 4, 4);
        fill(Material.STONE, -2, 2, 66, 66, 4, 4);
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(2_000_000);
        press();
        assertEquals(7.5, alice.getLocation().getZ(), 1e-9, "a block above the head is no wall");
    }

    @Test
    void aWallRightInFrontRefusesTheStepWithAWordOnTheActionBarAndNoCooldownIsConsumed() {
        fill(Material.STONE, -2, 2, 64, 65, 1, 1);
        holdCrown(1);

        PlayerSwapHandItemsEvent refused = press();

        assertTrue(refused.isCancelled(), "the swap is still cancelled");
        assertEquals(0.5, alice.getLocation().getZ(), 1e-9);
        assertTrue(steps.isEmpty());
        assertNull(alice.getPotionEffect(PotionEffectType.RESISTANCE));
        assertEquals("No safe ground to step to.", PlainTextComponentSerializer.plainText().serialize(alice.nextActionBar()));

        // The wall comes down; no time has passed, and the step is there to use.
        fill(Material.AIR, -2, 2, 64, 65, 1, 1);
        press();
        assertEquals(7.5, alice.getLocation().getZ(), 1e-9, "the refusal started no cooldown");
    }

    @Test
    void aStepNeverLandsOverTheVoidItLandsOnTheLastFloorBeforeTheGapOrIsRefused() {
        fill(Material.AIR, -3, 3, FLOOR_Y, FLOOR_Y, 5, 20); // the floor ends at z = 4.99
        holdCrown(3);

        press();

        assertEquals(4.5, alice.getLocation().getZ(), 1e-9, "on the last block of floor");
        assertTrue(world.getBlockAt(0, FLOOR_Y, 4).getType().isSolid());

        fill(Material.AIR, -3, 3, FLOOR_Y, FLOOR_Y, -3, 4);
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(1_000_000);
        PlayerSwapHandItemsEvent none = press();

        assertTrue(none.isCancelled());
        assertEquals(0.5, alice.getLocation().getZ(), 1e-9, "no floor anywhere ahead: refused");
    }

    @Test
    void aStepNeverLandsInLavaWaterFireOrOnMagmaAndNeverOnTheFarSideOfAPoolItCannotCross() {
        fill(Material.LAVA, -3, 3, FLOOR_Y, FLOOR_Y, 8, 12);
        holdCrown(3);
        press();
        assertEquals(7.5, alice.getLocation().getZ(), 1e-9, "short of the lava");

        fill(Material.AIR, -3, 3, 64, 64, 8, 12);
        fill(Material.MAGMA_BLOCK, -3, 3, FLOOR_Y, FLOOR_Y, 6, 20);
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(1_000_000);
        press();
        assertEquals(5.5, alice.getLocation().getZ(), 1e-9, "never onto magma");

        fill(Material.END_STONE, -3, 3, FLOOR_Y, FLOOR_Y, 6, 20);
        fill(Material.FIRE, -3, 3, 64, 64, 4, 20);
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(2_000_000);
        press();
        assertEquals(3.5, alice.getLocation().getZ(), 1e-9, "never into fire");

        fill(Material.AIR, -3, 3, 64, 64, 4, 20);
        fill(Material.WATER, -3, 3, 64, 64, 4, 20);
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(3_000_000);
        press();
        assertEquals(3.5, alice.getLocation().getZ(), 1e-9, "never into water");
    }

    @Test
    void aLowCeilingStopsTheStepAndAShortDropIsTakenButNotALongOne() {
        fill(Material.STONE, -3, 3, 65, 65, 6, 20); // head height beyond z = 6 is stone
        holdCrown(3);
        press();
        assertEquals(5.5, alice.getLocation().getZ(), 1e-9, "a ceiling that would not clear the head");

        fill(Material.AIR, -3, 3, 65, 65, 6, 20);
        fill(Material.AIR, -3, 3, FLOOR_Y - 2, FLOOR_Y, 6, 20);
        fill(Material.END_STONE, -3, 3, FLOOR_Y - 3, FLOOR_Y - 3, 6, 20); // the ground is three below beyond z = 6
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(1_000_000);
        press();
        assertEquals(11.5, alice.getLocation().getZ(), 1e-9, "three blocks down is taken");
        assertEquals(61.0, alice.getLocation().getY(), 1e-9);

        fill(Material.AIR, -3, 3, FLOOR_Y - 3, FLOOR_Y - 3, 6, 20);
        fill(Material.END_STONE, -3, 3, FLOOR_Y - 5, FLOOR_Y - 5, 6, 20); // five below: further than a step may fall
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        clock.set(2_000_000);
        press();
        assertEquals(5.5, alice.getLocation().getZ(), 1e-9, "five blocks down is not");
    }

    // --- never out of a Guardian arena ---

    @Test
    void insideAnArenaTheLandingStaysInsideItWhateverTheRange() {
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 10, 80, 5)); // ends at z = 6
        holdCrown(3);

        press();

        assertEquals(5.5, alice.getLocation().getZ(), 1e-9, "the last block of the arena");
        assertTrue(arenas.get(SovereignFight.GUARDIAN_ID).orElseThrow().contains(alice.getLocation()));
    }

    @Test
    void anArenaWithTheWearerOnItsEdgeLeavesNoStepOutOfIt() {
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 10, 80, 0)); // ends at z = 1
        alice.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        holdCrown(3);

        PlayerSwapHandItemsEvent refused = press();

        assertTrue(refused.isCancelled());
        assertEquals(0.5, alice.getLocation().getZ(), 1e-9, "nowhere to step inside: refused, not carried out");
        assertTrue(steps.isEmpty());
    }

    @Test
    void outsideEveryArenaOrInAnotherWorldTheArenaIsNoLimit() {
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, 30, 10, 80, 40)); // far away
        holdCrown(3);
        press();
        assertEquals(11.5, alice.getLocation().getZ(), 1e-9);

        World other = server.addSimpleWorld("elsewhere");
        floor(other, -20, 20, -20, 20);
        alice.teleport(new Location(other, 0.5, 64, 0.5, 0f, 0f));
        clock.set(1_000_000);
        press();
        assertEquals(11.5, alice.getLocation().getZ(), 1e-9, "an arena in another world does not hold her");
    }

    @Test
    void theStepAcrossAnArenaDoesNotSkipItsEdgeEvenWhenGroundBeyondIsFine() {
        arenas.set(Arena.ofCorners(SovereignFight.GUARDIAN_ID, world, -10, 60, -10, 10, 80, 8)); // ends at z = 9
        holdCrown(3);

        press();

        assertEquals(8.5, alice.getLocation().getZ(), 1e-9);
        assertTrue(alice.getLocation().getZ() < 9);
    }
}
