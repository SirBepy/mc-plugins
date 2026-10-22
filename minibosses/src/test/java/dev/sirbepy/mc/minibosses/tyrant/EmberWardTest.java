package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.relic.RelicActiveListener;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Relics;
import dev.sirbepy.mc.minibosses.sentinel.HeartOfTheWild;
import dev.sirbepy.mc.minibosses.sentinel.SentinelFight;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Zombie;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.plugin.PluginMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Ashen Core's sneak + swap-hands active, through the real {@link RelicActiveListener}. */
class EmberWardTest {

    private ServerMock server;
    private PluginMock plugin;
    private WorldMock world;
    private PlayerMock alice;
    private PlayerMock bob;
    private AshenCore core;
    private HeartOfTheWild heart;
    private RelicRanks ranks;
    private final AtomicLong clock = new AtomicLong(0);
    private final List<Double> visualRadii = new ArrayList<>();

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.createMockPlugin();
        world = server.addSimpleWorld("world");
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
        alice.teleport(new Location(world, 0, 64, 0));
        bob.teleport(new Location(world, 2, 64, 0));

        core = new AshenCore(plugin);
        heart = new HeartOfTheWild(plugin);
        ranks = new RelicRanks(plugin);
        Relics relics = new Relics();
        relics.register(SentinelFight.GUARDIAN_ID, Material.HEART_OF_THE_SEA, heart::isHeartOfTheWild);
        relics.register(TyrantFight.GUARDIAN_ID, Material.NETHER_STAR, core::isAshenCore);
        EmberWard ward = new EmberWard((caster, radius) -> visualRadii.add(radius));
        server.getPluginManager().registerEvents(new RelicActiveListener(relics, ranks, clock::get, List.of(ward)), plugin);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private void holdInOffHand(ItemStack relic) {
        alice.getInventory().setItemInOffHand(relic);
    }

    private PlayerSwapHandItemsEvent pressSwap() {
        PlayerSwapHandItemsEvent event = new PlayerSwapHandItemsEvent(alice,
                alice.getInventory().getItemInOffHand(), alice.getInventory().getItemInMainHand());
        server.getPluginManager().callEvent(event);
        return event;
    }

    private Zombie zombieAt(double x, double z) {
        return zombieAt(world, x, z);
    }

    private static Zombie zombieAt(World in, double x, double z) {
        return in.spawn(new Location(in, x, 64, z), Zombie.class);
    }

    private String lastMessage() {
        Component message = alice.nextComponentMessage();
        assertNotNull(message, "expected a chat line");
        return PlainTextComponentSerializer.plainText().serialize(message);
    }

    // --- rank I ---

    @Test
    void sneakSwapWithTheCoreCancelsTheSwapShieldsTheWearerAndShovesAndIgnitesZombies() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        alice.setFireTicks(100);
        Zombie zombie = zombieAt(3, 0);

        PlayerSwapHandItemsEvent event = pressSwap();

        assertTrue(event.isCancelled(), "the swap is cancelled so the relic stays in the off hand");
        assertEquals(0, alice.getFireTicks(), "the wearer is put out");
        PotionEffect fire = alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE);
        assertNotNull(fire, "the wearer is immune to fire");
        assertEquals(8 * 20, fire.getDuration());
        PotionEffect guard = alice.getPotionEffect(PotionEffectType.RESISTANCE);
        assertNotNull(guard, "and takes less damage");
        assertEquals(0, guard.getAmplifier());
        assertEquals(4 * 20, guard.getDuration());
        assertTrue(zombie.getVelocity().getX() > 0.9, "the zombie is shoved away from the wearer: " + zombie.getVelocity());
        assertEquals(0.35, zombie.getVelocity().getY(), 1e-9);
        assertEquals(4 * 20, zombie.getFireTicks(), "and set alight");
        assertEquals(List.of(4.0), visualRadii);
    }

    @Test
    void thePassiveStaysAsItWasTheActiveDoesNotReplaceIt() {
        holdInOffHand(core.create());
        alice.setSneaking(true);

        pressSwap();

        assertEquals(Material.NETHER_STAR, alice.getInventory().getItemInOffHand().getType(), "the relic stays put");
        assertTrue(core.isAshenCore(alice.getInventory().getItemInOffHand()));
        core.tick(alice);
        assertNotNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE));
    }

    @Test
    void playersAreNeverShovedOrBurnedAndGetNothingFromTheWardButTheWearer() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        bob.setFireTicks(0);

        pressSwap();

        assertEquals(0, bob.getVelocity().lengthSquared(), 1e-9, "a player beside the wearer is not shoved");
        assertEquals(0, bob.getFireTicks(), "nor set alight");
        assertNull(bob.getPotionEffect(PotionEffectType.FIRE_RESISTANCE), "nor shielded: the ward is the wearer's");
        assertNull(bob.getPotionEffect(PotionEffectType.RESISTANCE));
    }

    @Test
    void aGuardianBossAndItsFightEntitiesAreNeverShovedOrBurned() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        Zombie guardian = zombieAt(3, 0);
        guardian.getPersistentDataContainer().set(new NamespacedKey("minibosses", "guardian"),
                PersistentDataType.STRING, TyrantFight.GUARDIAN_ID);
        Zombie minion = zombieAt(-3, 0);
        minion.addScoreboardTag(FightEntities.TAG);

        pressSwap();

        for (Zombie untouched : List.of(guardian, minion)) {
            assertEquals(0, untouched.getVelocity().lengthSquared(), 1e-9);
            assertFalse(untouched.getFireTicks() > 0, "not set alight");
        }
    }

    @Test
    void passiveAnimalsAndMobsOutOfRangeAreLeftAlone() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        Cow cow = world.spawn(new Location(world, 2, 64, 0), Cow.class);
        Zombie far = zombieAt(4.5, 0);

        pressSwap();

        assertEquals(0, cow.getVelocity().lengthSquared(), 1e-9, "a cow is not hostile");
        assertFalse(cow.getFireTicks() > 0);
        assertEquals(0, far.getVelocity().lengthSquared(), 1e-9, "rank I reaches 4 blocks, not 4.5");
        assertFalse(far.getFireTicks() > 0);
    }

    // --- the trigger ---

    @Test
    void notSneakingDoesNothingSpecial() {
        holdInOffHand(core.create());
        alice.setSneaking(false);
        Zombie zombie = zombieAt(3, 0);

        PlayerSwapHandItemsEvent event = pressSwap();

        assertFalse(event.isCancelled());
        assertNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE));
        assertEquals(0, zombie.getVelocity().lengthSquared(), 1e-9);
        assertTrue(visualRadii.isEmpty());
    }

    @Test
    void theCoreInTheMainHandOnlyDoesNothing() {
        alice.getInventory().setItemInMainHand(core.create());
        alice.setSneaking(true);

        PlayerSwapHandItemsEvent event = pressSwap();

        assertFalse(event.isCancelled());
        assertNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE));
        assertTrue(visualRadii.isEmpty());
    }

    @Test
    void nothingWithoutTheRelicInTheOffHand() {
        holdInOffHand(new ItemStack(Material.NETHER_STAR));
        alice.setSneaking(true);

        assertFalse(pressSwap().isCancelled(), "a vanilla nether star");
        holdInOffHand(heart.create());
        assertFalse(pressSwap().isCancelled(), "another Guardian's relic has no active registered here");
        holdInOffHand(new ItemStack(Material.AIR));
        assertFalse(pressSwap().isCancelled(), "an empty off hand");
        assertTrue(visualRadii.isEmpty());
        assertNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE));
    }

    @Test
    void anAshenCoreSavedBeforeRanksExistedWardsAtRankI() {
        ItemStack old = core.create();
        assertEquals(1, ranks.rankOf(old));
        holdInOffHand(old);
        alice.setSneaking(true);

        pressSwap();

        assertEquals(List.of(4.0), visualRadii);
    }

    @Test
    void itWorksInAnyWorldNotJustTheNether() {
        World nether = server.addSimpleWorld("world_nether");
        alice.teleport(new Location(nether, 0, 64, 0));
        holdInOffHand(core.create());
        alice.setSneaking(true);
        Zombie zombie = zombieAt(nether, 3, 0);

        assertTrue(pressSwap().isCancelled());

        assertNotNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE));
        assertTrue(zombie.getFireTicks() > 0);
    }

    // --- the cooldown and the ranks ---

    @Test
    void theCooldownBlocksASecondWardAndTheMessageNamesTheSecondsLeft() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        pressSwap();
        alice.removePotionEffect(PotionEffectType.FIRE_RESISTANCE);
        visualRadii.clear();

        clock.set(30_000);
        PlayerSwapHandItemsEvent second = pressSwap();

        assertTrue(second.isCancelled(), "the swap stays cancelled while recharging");
        assertNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE), "no second ward during the cooldown");
        assertTrue(visualRadii.isEmpty());
        assertEquals("Ember Ward is recharging: 30s left.", lastMessage());

        clock.set(60_000);
        assertTrue(pressSwap().isCancelled());
        assertNotNull(alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE), "off cooldown after the rank I 60 s");
    }

    @Test
    void theCooldownIsPerPlayer() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        pressSwap();
        bob.getInventory().setItemInOffHand(core.create());
        bob.setSneaking(true);

        PlayerSwapHandItemsEvent bobs = new PlayerSwapHandItemsEvent(bob,
                bob.getInventory().getItemInOffHand(), bob.getInventory().getItemInMainHand());
        server.getPluginManager().callEvent(bobs);

        assertNotNull(bob.getPotionEffect(PotionEffectType.FIRE_RESISTANCE), "Alice's cooldown is not Bob's");
    }

    @Test
    void rankIIWidensTheRadiusLengthensTheShieldAndShortensTheCooldown() {
        holdInOffHand(ranks.withRank(core.create(), 2));
        alice.setSneaking(true);
        Zombie zombie = zombieAt(4.5, 0);

        pressSwap();

        assertEquals(List.of(5.0), visualRadii);
        assertTrue(zombie.getVelocity().getX() > 0.9, "rank II reaches 4.5 blocks");
        assertEquals(5 * 20, zombie.getFireTicks());
        assertEquals(10 * 20, alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE).getDuration());
        PotionEffect guard = alice.getPotionEffect(PotionEffectType.RESISTANCE);
        assertEquals(0, guard.getAmplifier());
        assertEquals(5 * 20, guard.getDuration());

        clock.set(49_000);
        pressSwap();
        assertEquals("Ember Ward is recharging: 1s left.", lastMessage());
        clock.set(50_000);
        visualRadii.clear();
        pressSwap();
        assertEquals(1, visualRadii.size(), "rank II recharges in 50 s");
    }

    @Test
    void rankIIIReachesSixBlocksShieldsTwiceAsHardForSixSecondsAndRechargesInFortySeconds() {
        holdInOffHand(ranks.withRank(core.create(), 3));
        alice.setSneaking(true);
        Zombie zombie = zombieAt(5.5, 0);

        pressSwap();

        assertEquals(List.of(6.0), visualRadii);
        assertTrue(zombie.getVelocity().getX() > 0.9, "rank III reaches 5.5 blocks");
        assertEquals(6 * 20, zombie.getFireTicks());
        assertEquals(12 * 20, alice.getPotionEffect(PotionEffectType.FIRE_RESISTANCE).getDuration());
        PotionEffect guard = alice.getPotionEffect(PotionEffectType.RESISTANCE);
        assertEquals(1, guard.getAmplifier(), "Resistance II");
        assertEquals(6 * 20, guard.getDuration());

        clock.set(39_000);
        assertTrue(pressSwap().isCancelled());
        assertEquals("Ember Ward is recharging: 1s left.", lastMessage());
        clock.set(40_000);
        visualRadii.clear();
        pressSwap();
        assertEquals(1, visualRadii.size(), "rank III recharges in 40 s");
    }

    @Test
    void theCooldownShortensWithEachRank() {
        EmberWard ward = new EmberWard((caster, radius) -> {
        });
        assertEquals(60, ward.cooldownSeconds(1));
        assertEquals(50, ward.cooldownSeconds(2));
        assertEquals(40, ward.cooldownSeconds(3));
        assertEquals(60, ward.cooldownSeconds(0), "below rank I reads as rank I");
        assertEquals(40, ward.cooldownSeconds(9), "above rank III reads as rank III");
        assertEquals(TyrantFight.GUARDIAN_ID, ward.guardianId());
        assertEquals("Ember Ward", ward.name());
    }

    @Test
    void theWardPlacesNoFireAndChangesNoBlocks() {
        holdInOffHand(core.create());
        alice.setSneaking(true);
        zombieAt(2, 2);

        pressSwap();

        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                assertEquals(Material.AIR, world.getBlockAt(x, 64, z).getType());
            }
        }
    }
}
