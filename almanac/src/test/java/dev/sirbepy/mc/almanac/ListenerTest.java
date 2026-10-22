package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.listener.BreedingListener;
import dev.sirbepy.mc.almanac.listener.FishingListener;
import dev.sirbepy.mc.almanac.listener.HarvestListener;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Tier;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Cow;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ListenerTest extends AlmanacTestBase {

    @BeforeEach
    void registerListeners() {
        Plugin plugin = MockBukkit.createMockPlugin();
        var pm = server.getPluginManager();
        pm.registerEvents(new HarvestListener(service, engine, announcer, dice), plugin);
        pm.registerEvents(new FishingListener(service, engine, announcer), plugin);
        pm.registerEvents(new BreedingListener(engine, announcer), plugin);
    }

    // ---- farming ----

    private Block crop(Material type, int age) {
        Block block = world.getBlockAt(3, 64, 3);
        block.setType(type);
        Ageable data = (Ageable) block.getBlockData();
        data.setAge(age);
        block.setBlockData(data);
        return block;
    }

    // The test world is at tick 0 (dawn) with clear weather. Wheat at dawn fits an uncommon and a common piece
    // and nothing rarer, so a tier with no fitting piece is never rolled: uncommon misses, common hits.
    private void commonRollSucceeds() {
        dice.queueDoubles(0.99, 0.001);
    }

    // A cod cast by day in the test world's plains (the inland group) fits only the Cork Float, so the common
    // roll is the only one made.
    private void fishRollSucceeds() {
        world.setTime(6_000);
        dice.queueDoubles(0.01);
    }

    @Test
    void breakingAFullyGrownCropRollsAPiece() {
        commonRollSucceeds();
        server.getPluginManager().callEvent(new BlockBreakEvent(crop(Material.WHEAT, 7), alice));
        assertEquals(1, totalOwned(alice));
    }

    @Test
    void aCropThatIsNotFullyGrownNeverRolls() {
        commonRollSucceeds();
        server.getPluginManager().callEvent(new BlockBreakEvent(crop(Material.WHEAT, 6), alice));
        assertEquals(0, totalOwned(alice));
        assertEquals(2, dice.leftover().size(), "the dice were not touched");
    }

    @Test
    void anAgeableThatIsNotACropNeverRolls() {
        commonRollSucceeds();
        server.getPluginManager().callEvent(new BlockBreakEvent(crop(Material.KELP, 25), alice));
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void creativeBreaksNeverRoll() {
        alice.setGameMode(GameMode.CREATIVE);
        commonRollSucceeds();
        server.getPluginManager().callEvent(new BlockBreakEvent(crop(Material.WHEAT, 7), alice));
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void aCancelledBreakNeverRolls() {
        commonRollSucceeds();
        BlockBreakEvent event = new BlockBreakEvent(crop(Material.WHEAT, 7), alice);
        event.setCancelled(true);
        server.getPluginManager().callEvent(event);
        assertEquals(0, totalOwned(alice));
    }

    // ---- Green Thumb ----

    private ItemStack harvest(Material type, int age, int dropped) {
        Block block = crop(type, age);
        Item item = world.dropItem(block.getLocation(), new ItemStack(Material.WHEAT, dropped));
        // MockBukkit's snapshot loses the crop's age; a real server's keeps it, so pin it on the state.
        var state = block.getState();
        state.setBlockData(block.getBlockData());
        server.getPluginManager().callEvent(new BlockDropItemEvent(block, state, alice, new ArrayList<>(List.of(item))));
        return item.getItemStack();
    }

    @Test
    void greenThumbAddsOneItemToTheHarvest() {
        giveSet(alice, "green_thumb");
        dice.queueDoubles(0.05);
        assertEquals(3, harvest(Material.WHEAT, 7, 2).getAmount());
    }

    @Test
    void withoutGreenThumbTheHarvestIsUntouched() {
        dice.queueDoubles(0.0);
        assertEquals(2, harvest(Material.WHEAT, 7, 2).getAmount());
    }

    @Test
    void greenThumbMissesAboveItsChance() {
        giveSet(alice, "green_thumb");
        dice.queueDoubles(0.15);
        assertEquals(2, harvest(Material.WHEAT, 7, 2).getAmount());
    }

    @Test
    void masterBotanistWidensTheGreenThumbWindow() {
        giveSet(alice, "green_thumb");
        giveSet(alice, "master_botanist");
        dice.queueDoubles(0.15);
        assertEquals(3, harvest(Material.WHEAT, 7, 2).getAmount());
    }

    @Test
    void greenThumbNeverAppliesToAnImmatureCrop() {
        giveSet(alice, "green_thumb");
        dice.queueDoubles(0.0);
        assertEquals(2, harvest(Material.WHEAT, 3, 2).getAmount());
    }

    @Test
    void greenThumbDoesNotRollACollectiblePiece() {
        giveSet(alice, "green_thumb");
        int before = totalOwned(alice);
        dice.queueDoubles(0.0);
        harvest(Material.WHEAT, 7, 2);
        assertEquals(before, totalOwned(alice));
    }

    // ---- fishing ----

    private PlayerFishEvent fish(PlayerFishEvent.State state, org.bukkit.entity.Entity caught, FishHook hook) {
        PlayerFishEvent event = new PlayerFishEvent(alice, caught, hook, state);
        server.getPluginManager().callEvent(event);
        return event;
    }

    /** A hook that only remembers its wait bounds; MockBukkit has no fishing hook. */
    private static final class HookState {
        int min = 100;
        int max = 600;
    }

    private static FishHook hook(HookState state) {
        return (FishHook) Proxy.newProxyInstance(FishHook.class.getClassLoader(), new Class<?>[] {FishHook.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getMinWaitTime" -> state.min;
            case "getMaxWaitTime" -> state.max;
            case "setMinWaitTime" -> {
                state.min = (int) args[0];
                yield null;
            }
            case "setMaxWaitTime" -> {
                state.max = (int) args[0];
                yield null;
            }
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "FakeHook";
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    @Test
    void catchingAFishRollsAPiece() {
        fishRollSucceeds();
        fish(PlayerFishEvent.State.CAUGHT_FISH, world.dropItem(new Location(world, 0, 64, 0), new ItemStack(Material.COD)), hook(new HookState()));
        assertEquals(1, totalOwned(alice));
        assertEquals(Category.FISHING, catalog.pieces().stream().filter(p -> owns(alice, p.id())).findFirst().orElseThrow().category());
    }

    @Test
    void anEmptyCastNeverRolls() {
        fishRollSucceeds();
        fish(PlayerFishEvent.State.FAILED_ATTEMPT, null, hook(new HookState()));
        fish(PlayerFishEvent.State.REEL_IN, null, hook(new HookState()));
        fish(PlayerFishEvent.State.BITE, null, hook(new HookState()));
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void anItemHookedAsAnEntityRollsButARealMobDoesNot() {
        fishRollSucceeds();
        fish(PlayerFishEvent.State.CAUGHT_ENTITY, world.spawn(new Location(world, 0, 64, 0), Cow.class), hook(new HookState()));
        assertEquals(0, totalOwned(alice));

        fish(PlayerFishEvent.State.CAUGHT_ENTITY, world.dropItem(new Location(world, 0, 64, 0), new ItemStack(Material.COD)), hook(new HookState()));
        assertEquals(1, totalOwned(alice));
    }

    @Test
    void anglersInstinctShortensTheBiteTimer() {
        giveSet(alice, "anglers_instinct");
        HookState state = new HookState();
        fish(PlayerFishEvent.State.FISHING, null, hook(state));
        assertEquals(85, state.min);
        assertEquals(510, state.max);
    }

    @Test
    void withoutAnglersInstinctTheTimerIsUntouched() {
        HookState state = new HookState();
        fish(PlayerFishEvent.State.FISHING, null, hook(state));
        assertEquals(100, state.min);
        assertEquals(600, state.max);
    }

    @Test
    void castingDoesNotRollAPiece() {
        giveSet(alice, "anglers_instinct");
        int before = totalOwned(alice);
        fishRollSucceeds();
        fish(PlayerFishEvent.State.FISHING, null, hook(new HookState()));
        assertEquals(before, totalOwned(alice));
    }

    // ---- breeding ----

    private void breed(org.bukkit.entity.LivingEntity breeder) {
        Cow mother = world.spawn(new Location(world, 1, 64, 1), Cow.class);
        Cow father = world.spawn(new Location(world, 2, 64, 1), Cow.class);
        Cow baby = world.spawn(new Location(world, 1, 64, 2), Cow.class);
        server.getPluginManager().callEvent(new EntityBreedEvent(baby, mother, father, breeder, new ItemStack(Material.WHEAT), 1));
    }

    @Test
    void aBabyBredByAPlayerRollsAPiece() {
        // A cow calf at dawn fits an uncommon and a common piece.
        dice.queueDoubles(0.99, 0.01);
        breed(alice);
        assertEquals(1, totalOwned(alice));
        assertTrue(catalog.pieces().stream().filter(p -> owns(alice, p.id())).allMatch(p -> p.category() == Category.BREEDING));
    }

    @Test
    void aBabyWithNoPlayerBreederNeverRolls() {
        dice.queueDoubles(0.99, 0.01);
        breed(null);
        assertEquals(0, totalOwned(alice));
    }

    @Test
    void twoBabiesInsideTheCooldownRollOnce() {
        dice.queueDoubles(0.99, 0.01);
        breed(alice);
        dice.queueDoubles(0.99, 0.01);
        breed(alice);
        assertEquals(1, totalOwned(alice));
    }

    @Test
    void aCancelledBreedingNeverRolls() {
        Cow mother = world.spawn(new Location(world, 1, 64, 1), Cow.class);
        Cow father = world.spawn(new Location(world, 2, 64, 1), Cow.class);
        Cow baby = world.spawn(new Location(world, 1, 64, 2), Cow.class);
        EntityBreedEvent event = new EntityBreedEvent(baby, mother, father, alice, new ItemStack(Material.WHEAT), 1);
        event.setCancelled(true);
        dice.queueDoubles(0.99, 0.01);
        server.getPluginManager().callEvent(event);
        assertFalse(owns(alice, first(Category.BREEDING, Tier.COMMON).id()));
        assertEquals(0, totalOwned(alice));
    }
}
