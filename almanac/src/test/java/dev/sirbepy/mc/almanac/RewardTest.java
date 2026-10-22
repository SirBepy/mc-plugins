package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.reward.EggMarket;
import dev.sirbepy.mc.almanac.reward.GooseKeeper;
import dev.sirbepy.mc.almanac.reward.Reward;
import dev.sirbepy.mc.almanac.reward.RewardClaims;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import dev.sirbepy.mc.almanac.reward.TitleService;
import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Material;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Item;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.ServicePriority;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pending-rewards list, /almanac claim, the Golden Goose, golden egg sales and the Master Breeder title. */
class RewardTest extends AlmanacTestBase {

    private static final long DAY = 86_400_000L;

    private int helmets(org.bukkit.entity.Player player) {
        int n = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (RewardItems.isAntlerHelmet(stack)) {
                n++;
            }
        }
        return n;
    }

    private void fillInventory() {
        for (int slot = 0; slot < 36; slot++) {
            alice.getInventory().setItem(slot, new ItemStack(Material.DIRT));
        }
    }

    // ---- pending list and claim ----

    @Test
    void completingASetQueuesItsRewardOnce() {
        giveSet(alice, "keeper_of_the_herd");
        var state = service.collection(alice.getUniqueId()).rewards();
        assertTrue(state.isPending("antler_helmet"));
        assertEquals(List.of(), service.syncRewards(alice.getUniqueId()), "a second sync queues nothing new");
    }

    @Test
    void anIncompleteSetQueuesNothing() {
        service.grant(alice.getUniqueId(), piece("kh_cowbell"));
        assertTrue(service.collection(alice.getUniqueId()).rewards().pending().isEmpty());
    }

    @Test
    void claimGivesTheItemAndClearsThePending() {
        giveSet(alice, "keeper_of_the_herd");
        var deliveries = claims.claim(alice);
        assertEquals(1, deliveries.size());
        assertTrue(deliveries.get(0).given());
        assertEquals(1, helmets(alice));
        assertTrue(service.collection(alice.getUniqueId()).rewards().pending().isEmpty());
    }

    @Test
    void claimingTwiceNeverDeliversTwice() {
        giveSet(alice, "keeper_of_the_herd");
        claims.claim(alice);
        claims.claim(alice);
        assertEquals(1, helmets(alice));
    }

    @Test
    void aFullInventoryKeepsTheRewardPendingUntilThereIsRoom() {
        giveSet(alice, "keeper_of_the_herd");
        fillInventory();
        assertFalse(claims.claim(alice).get(0).given());
        assertEquals(0, helmets(alice));
        assertTrue(service.collection(alice.getUniqueId()).rewards().isPending("antler_helmet"));

        alice.getInventory().setItem(0, null);
        assertTrue(claims.claim(alice).get(0).given());
        assertEquals(1, helmets(alice));
    }

    @Test
    void aResetOrRecompletingNeverQueuesADeliveredRewardAgain() {
        giveSet(alice, "keeper_of_the_herd");
        claims.claim(alice);
        service.reset(alice.getUniqueId());
        giveSet(alice, "keeper_of_the_herd");
        assertTrue(service.collection(alice.getUniqueId()).rewards().pending().isEmpty());
        assertTrue(service.collection(alice.getUniqueId()).rewards().isDelivered("antler_helmet"));
    }

    @Test
    void aSetCompletedBeforeTheRewardExistedIsPickedUpBySync() {
        // Pieces added behind the service's back, like a collection saved by phase 1.
        set("master_breeder").pieces().forEach(p -> service.collection(alice.getUniqueId()).add(p.id()));
        assertTrue(service.collection(alice.getUniqueId()).rewards().pending().isEmpty());
        assertEquals(List.of(Reward.MONUMENT), service.syncRewards(alice.getUniqueId()));
    }

    @Test
    void nothingToClaimReturnsNothing() {
        assertTrue(claims.claim(alice).isEmpty());
    }

    @Test
    void rewardStateSurvivesARestart() {
        giveSet(alice, "keeper_of_the_herd");
        giveSet(alice, "master_breeder");
        claims.claim(alice);
        store.saveAll();

        AlmanacStore fresh = new AlmanacStore(new File(dataDir.toFile(), "players"), Logger.getLogger("almanac-test"));
        var state = fresh.get(alice.getUniqueId()).rewards();
        assertTrue(state.isDelivered("antler_helmet"));
        assertTrue(state.isDelivered("breeding_monument"));
        assertTrue(state.pending().isEmpty());
    }

    @Test
    void theHelmetIsAHeadItemWithNoArmourAssetAndATag() {
        ItemStack helmet = RewardItems.antlerHelmet();
        var equippable = helmet.getItemMeta().getEquippable();
        assertEquals(EquipmentSlot.HEAD, equippable.getSlot());
        assertNull(equippable.getModel(), "no asset id, so the client draws the item model on the head");
        assertTrue(RewardItems.isAntlerHelmet(helmet));
        assertFalse(RewardItems.isAntlerHelmet(new ItemStack(Material.PAPER)));
        assertEquals("claudesmp:almanac/antler_helmet", helmet.getItemMeta().getItemModel().toString());
    }

    // ---- Golden Goose ----

    private Chicken geeseOf(org.bukkit.entity.Player owner) {
        UUID id = service.collection(owner.getUniqueId()).rewards().gooseId();
        return (Chicken) server.getEntity(id);
    }

    @Test
    void claimingSpawnsAnOwnedInvulnerableScaledGoose() {
        giveSet(alice, "keeper_of_the_flock");
        var delivery = claims.claim(alice).get(0);
        assertEquals(GooseKeeper.Claim.SPAWNED, delivery.goose().claim());
        Chicken goose = geeseOf(alice);
        assertNotNull(goose);
        assertEquals(alice.getUniqueId(), RewardItems.ownerOf(goose, RewardItems.GOLDEN_GOOSE));
        assertTrue(goose.isInvulnerable());
        assertEquals(Integer.MAX_VALUE, goose.getEggLayTime(), "no vanilla egg");
        assertTrue(pinned.contains(goose), "the goose is kept from despawning");
    }

    @Test
    void aLiveGooseIsReportedNotDuplicated() {
        giveSet(alice, "keeper_of_the_flock");
        claims.claim(alice);
        var again = claims.claim(alice).get(0);
        assertEquals(GooseKeeper.Claim.ALIVE, again.goose().claim());
        assertEquals(1, world.getEntitiesByClass(Chicken.class).stream()
                .filter(c -> RewardItems.ownerOf(c, RewardItems.GOLDEN_GOOSE) != null).count());
    }

    @Test
    void aLostGooseCanBeReclaimedOnlyAfterSevenDays() {
        giveSet(alice, "keeper_of_the_flock");
        claims.claim(alice);
        geeseOf(alice).remove();

        now += 3 * DAY;
        var early = claims.claim(alice).get(0);
        assertEquals(GooseKeeper.Claim.COOLDOWN, early.goose().claim());
        assertEquals(4, early.goose().daysLeft());

        now += 4 * DAY;
        assertEquals(GooseKeeper.Claim.RECLAIMED, claims.claim(alice).get(0).goose().claim());
        assertNotNull(geeseOf(alice));
    }

    @Test
    void anOlderGooseThatTurnsUpLaterIsRemovedSoThereIsOnlyOne() {
        giveSet(alice, "keeper_of_the_flock");
        claims.claim(alice);
        Chicken original = geeseOf(alice);
        // The reclaim path runs when the old goose is in an unloaded chunk; simulate it by forgetting it.
        service.collection(alice.getUniqueId()).rewards().setGoose(UUID.randomUUID(), now - 8 * DAY);
        geese.onLoad(List.of(original));
        assertFalse(original.isValid(), "the goose the file no longer points at is removed on load");
    }

    @Test
    void aStrangerCannotClaimAGoose() {
        var bob = server.addPlayer("Bob");
        assertEquals(GooseKeeper.Claim.NOT_ENTITLED, geese.claim(bob).claim());
    }

    @Test
    void theGooseLaysAnEggOnlyWhenDue() {
        giveSet(alice, "keeper_of_the_flock");
        claims.claim(alice);
        geese.tick();
        assertTrue(world.getEntitiesByClass(Item.class).isEmpty(), "not due yet");

        now += 121 * 60_000L;
        geese.tick();
        var eggsLaid = world.getEntitiesByClass(Item.class).stream().filter(i -> RewardItems.isGoldenEgg(i.getItemStack())).toList();
        assertEquals(1, eggsLaid.size());
        assertTrue(pinned.contains(eggsLaid.get(0)), "a laid egg is kept from despawning");

        geese.tick();
        assertEquals(1, world.getEntitiesByClass(Item.class).size(), "the next egg is two hours away");
    }

    @Test
    void claimingTheGooseAfterRegrantReplacesTheOldOne() {
        giveSet(alice, "keeper_of_the_flock");
        claims.claim(alice);
        Chicken first = geeseOf(alice);
        service.collection(alice.getUniqueId()).rewards().requeue("golden_goose");
        claims.claim(alice);
        assertFalse(first.isValid());
        assertNotNull(geeseOf(alice));
    }

    // ---- golden eggs ----

    private final List<Double> deposits = new ArrayList<>();

    private void bank() {
        Economy economy = (Economy) Proxy.newProxyInstance(Economy.class.getClassLoader(), new Class<?>[] {Economy.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "depositPlayer" -> {
                        deposits.add((Double) args[1]);
                        yield new EconomyResponse((Double) args[1], 0, EconomyResponse.ResponseType.SUCCESS, null);
                    }
                    case "isEnabled" -> true;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "FakeEconomy";
                    default -> null;
                });
        server.getServicesManager().register(Economy.class, economy, MockBukkit.createMockPlugin(), ServicePriority.Normal);
    }

    private int eggsHeld() {
        int n = 0;
        for (ItemStack stack : alice.getInventory().getContents()) {
            if (RewardItems.isGoldenEgg(stack)) {
                n += stack.getAmount();
            }
        }
        return n;
    }

    @Test
    void eachEggSellsForOneHundredCoins() {
        bank();
        alice.getInventory().addItem(RewardItems.goldenEgg(3));
        var sale = eggs.sell(alice);
        assertEquals(EggMarket.Result.SOLD, sale.result());
        assertEquals(List.of(300.0), deposits);
        assertEquals(0, eggsHeld());
    }

    @Test
    void aPlainGoldNuggetIsNeverBought() {
        bank();
        alice.getInventory().addItem(new ItemStack(Material.GOLD_NUGGET, 5));
        assertEquals(EggMarket.Result.NONE, eggs.sell(alice).result());
        assertTrue(deposits.isEmpty());
    }

    @Test
    void theDailyCapIsSixteenAndTheLeftoversStayInTheInventory() {
        bank();
        alice.getInventory().addItem(RewardItems.goldenEgg(20));
        var sale = eggs.sell(alice);
        assertEquals(16, sale.count());
        assertEquals(4, eggsHeld());
        assertEquals(EggMarket.Result.CAPPED, eggs.sell(alice).result());
        assertEquals(4, eggsHeld());
    }

    @Test
    void theCapIsPerDayAndResetsTomorrow() {
        bank();
        alice.getInventory().addItem(RewardItems.goldenEgg(32));
        eggs.sell(alice);
        now += DAY;
        assertEquals(16, eggs.sell(alice).count());
        assertEquals(0, eggsHeld());
    }

    @Test
    void theCapSurvivesARestart() {
        bank();
        alice.getInventory().addItem(RewardItems.goldenEgg(16));
        eggs.sell(alice);
        store.saveAll();
        AlmanacStore fresh = new AlmanacStore(new File(dataDir.toFile(), "players"), Logger.getLogger("almanac-test"));
        assertEquals(16, fresh.get(alice.getUniqueId()).rewards().eggsSoldOn(now / DAY));
    }

    @Test
    void withoutAnEconomyNoEggIsTaken() {
        alice.getInventory().addItem(RewardItems.goldenEgg(2));
        assertEquals(EggMarket.Result.NO_ECONOMY, eggs.sell(alice).result());
        assertEquals(2, eggsHeld());
    }

    // ---- title ----

    @Test
    void masterBreederShowsTheTitleAndResetHidesIt() {
        List<String> shown = new ArrayList<>();
        TitleService titles = new TitleService(service);
        titles.attach(new TitleService.Sink() {
            @Override
            public void show(UUID player, Component tag) {
                shown.add("show:" + net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(tag));
            }

            @Override
            public void hide(UUID player) {
                shown.add("hide");
            }
        });
        service.onChange(titles::refresh);

        giveSet(alice, "master_breeder");
        assertEquals("show:[Master Breeder] ", shown.get(shown.size() - 1));
        service.reset(alice.getUniqueId());
        assertEquals("hide", shown.get(shown.size() - 1));
    }
}
