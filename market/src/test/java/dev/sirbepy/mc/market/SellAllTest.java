package dev.sirbepy.mc.market;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.io.File;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sneak + right-click a [Sell] sign sells every stack of its item at the sign's per-item rate. */
class SellAllTest {

    // Fishmonger has two slots but only one buyer a day, so the second sign is a cleared spot.
    private static final String STALLS = """
            sign-block: spruce_wall_sign
            stalls:
              fishmonger:
                name: Fishmonger
                color: light_blue
                slots:
                  - {x: 5, y: 70, z: 0, facing: north}
                  - {x: 6, y: 70, z: 0, facing: north}
                buys:
                  - {item: cod, amount: 64, price: 8}
            """;

    @TempDir
    File dir;

    private ServerMock server;
    private WorldMock world;
    private Market market;
    private MarketConfig config;
    private SellAll sellAll;
    private final List<Double> paid = new ArrayList<>();
    private boolean bankOpen = true;
    private boolean bankBroken;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        var yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/config.yml")), StandardCharsets.UTF_8));
        config = new MarketConfig(yaml);
        market = new Market(MarketLayout.from(YamlConfiguration.loadConfiguration(new StringReader(STALLS))),
                new MobHeads(new YamlConfiguration()), () -> config, () -> "day-1", new Random(7),
                new File(dir, "state.yml"), Logger.getLogger("sell-all-test"));
        market.refresh();
        assertEquals(1, market.buying("fishmonger").size());
        market.apply(world);
        sellAll = new SellAll(market, () -> config, (p, amount) -> {
            if (bankBroken) {
                throw new IllegalStateException("deposit listener blew up");
            }
            if (!bankOpen) {
                return false;
            }
            paid.add(amount);
            return true;
        });
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PlayerMock sneaker() {
        PlayerMock player = server.addPlayer();
        player.setSneaking(true);
        return player;
    }

    private PlayerInteractEvent click(PlayerMock player, int x) {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, ItemStack.empty(),
                world.getBlockAt(x, 70, 0), BlockFace.NORTH, EquipmentSlot.HAND);
        sellAll.onInteract(event);
        return event;
    }

    private static int count(PlayerMock player, Material material) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && stack.getType() == material) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    /** Today's price rolled around the base, so the expected pay is read off the sign's own offer. */
    private double rate() {
        Offer offer = market.buying("fishmonger").getFirst();
        return offer.price().doubleValue() / offer.amount();
    }

    @Test
    void sneakingOnTheSignSellsEveryStackAtTheSignsPerItemRate() {
        PlayerMock player = sneaker();
        player.getInventory().addItem(new ItemStack(Material.COD, 64), new ItemStack(Material.COD, 64),
                new ItemStack(Material.COD, 10), new ItemStack(Material.STONE, 5));
        var event = click(player, 5);
        assertEquals(1, paid.size());
        assertEquals(rate() * 138, paid.getFirst(), 0.006);
        assertEquals(0, count(player, Material.COD));
        assertEquals(5, count(player, Material.STONE), "other items stay");
        assertTrue(event.isCancelled(), "Essentials and the sign editor must not also see the click");
        assertTrue(player.nextMessage().contains("138"));
    }

    @Test
    void aPlainClickIsLeftToEssentials() {
        PlayerMock player = server.addPlayer();
        player.getInventory().addItem(new ItemStack(Material.COD, 64), new ItemStack(Material.COD, 64));
        var event = click(player, 5);
        assertTrue(paid.isEmpty());
        assertEquals(128, count(player, Material.COD));
        assertFalse(event.isCancelled());
    }

    @Test
    void aSignSpotWithNoBuyerTodayIsIgnored() {
        PlayerMock player = sneaker();
        player.getInventory().addItem(new ItemStack(Material.COD, 64));
        var event = click(player, 6);
        assertTrue(paid.isEmpty());
        assertEquals(64, count(player, Material.COD));
        assertFalse(event.isCancelled());
    }

    @Test
    void aBrokenSignOrOneShowingAnotherItemSellsNothing() {
        PlayerMock player = sneaker();
        player.getInventory().addItem(new ItemStack(Material.COD, 64));
        world.getBlockAt(5, 70, 0).setType(Material.AIR);
        assertFalse(click(player, 5).isCancelled());
        // A sign the day's rotation has not rewritten yet still shows yesterday's item.
        market.apply(world);
        var sign = (org.bukkit.block.Sign) world.getBlockAt(5, 70, 0).getState();
        sign.getSide(org.bukkit.block.sign.Side.FRONT).line(2, Component.text("salmon"));
        sign.update();
        assertFalse(click(player, 5).isCancelled());
        assertTrue(paid.isEmpty());
        assertEquals(64, count(player, Material.COD));
    }

    @Test
    void theOffhandAndArmorAreNeverSweptAndAnOffhandClickIsIgnored() {
        PlayerMock player = sneaker();
        player.getInventory().setItemInOffHand(new ItemStack(Material.COD, 16));
        player.getInventory().setHelmet(new ItemStack(Material.COD, 1));
        player.getInventory().setItem(35, new ItemStack(Material.COD, 3));
        player.getInventory().setItem(0, new ItemStack(Material.COD, 5));
        var offHand = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, ItemStack.empty(),
                world.getBlockAt(5, 70, 0), BlockFace.NORTH, EquipmentSlot.OFF_HAND);
        sellAll.onInteract(offHand);
        assertTrue(paid.isEmpty());
        click(player, 5);
        // 8 left (hotbar 5 + last backpack slot 3), paid to the cent: price * 8 / 64.
        BigDecimal expected = market.buying("fishmonger").getFirst().price().multiply(BigDecimal.valueOf(8))
                .divide(BigDecimal.valueOf(64), 2, RoundingMode.HALF_UP);
        assertEquals(expected.doubleValue(), paid.getFirst());
        assertEquals(16, player.getInventory().getItemInOffHand().getAmount());
        assertEquals(1, player.getInventory().getHelmet().getAmount());
    }

    @Test
    void aNamedStackIsNotSwept() {
        PlayerMock player = sneaker();
        ItemStack named = new ItemStack(Material.COD, 3);
        ItemMeta meta = named.getItemMeta();
        meta.displayName(Component.text("Gary"));
        named.setItemMeta(meta);
        player.getInventory().addItem(named, new ItemStack(Material.COD, 64));
        click(player, 5);
        assertEquals(rate() * 64, paid.getFirst(), 0.006);
        assertEquals(3, count(player, Material.COD), "only the named stack is left");
    }

    /** Reg's More Foods relabels every beetroot and beetroot seed as a tomato or tomato seed. */
    @Test
    void moreFoodsTomatoesSellAsBeetroot() {
        PlayerMock player = sneaker();
        ItemStack tomatoes = new ItemStack(Material.BEETROOT, 64);
        tomatoes.editMeta(meta -> meta.itemName(Component.translatable("item.rmf.tomato")));
        ItemStack seeds = new ItemStack(Material.BEETROOT_SEEDS, 32);
        seeds.editMeta(meta -> meta.itemName(Component.translatable("item.rmf.tomato_seeds")));
        player.getInventory().addItem(tomatoes, seeds);
        sellAll.sell(player, new Offer("beetroot", 64, new BigDecimal("8")), Material.BEETROOT);
        assertEquals(List.of(8.0), paid);
        assertEquals(0, count(player, Material.BEETROOT));
        sellAll.sell(player, new Offer("beetroot_seeds", 64, new BigDecimal("2")), Material.BEETROOT_SEEDS);
        assertEquals(List.of(8.0, 1.0), paid);
    }

    @Test
    void havingNoneSellsAndPaysNothing() {
        PlayerMock player = sneaker();
        click(player, 5);
        assertTrue(paid.isEmpty());
        assertTrue(player.nextMessage().contains("no"));
    }

    @Test
    void anEconomyThatCannotPayKeepsTheItems() {
        bankOpen = false;
        PlayerMock player = sneaker();
        player.getInventory().addItem(new ItemStack(Material.COD, 64), new ItemStack(Material.COD, 20));
        click(player, 5);
        assertEquals(84, count(player, Material.COD));
        assertTrue(player.nextMessage().contains("can't pay"));
    }

    @Test
    void anEconomyThatThrowsKeepsTheItems() {
        bankBroken = true;
        PlayerMock player = sneaker();
        player.getInventory().addItem(new ItemStack(Material.COD, 64), new ItemStack(Material.COD, 20));
        assertThrows(IllegalStateException.class, () -> click(player, 5));
        assertEquals(84, count(player, Material.COD), "the stacks come back when the deposit throws");
    }

    @Test
    void theSaleLandsInsideTheMerchantsEyeBalanceWindow() {
        Map<UUID, Double> balances = new HashMap<>();
        List<Double> bonusPaid = new ArrayList<>();
        PlayerMock player = sneaker();
        balances.put(player.getUniqueId(), 0.0);
        var eye = new MerchantsEye(market, () -> config, p -> balances.get(p.getUniqueId()), (p, amount) -> {
            bonusPaid.add(amount);
            return true;
        }, id -> 0.10);
        var sale = new SellAll(market, () -> config, (p, amount) -> {
            balances.merge(p.getUniqueId(), amount, Double::sum);
            return true;
        });
        player.getInventory().addItem(new ItemStack(Material.COD, 64), new ItemStack(Material.COD, 64));
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, ItemStack.empty(),
                world.getBlockAt(5, 70, 0), BlockFace.NORTH, EquipmentSlot.HAND);
        eye.onInteractBefore(event);
        sale.onInteract(event);
        eye.onInteractAfter(event);
        assertEquals(1, bonusPaid.size());
        assertEquals(rate() * 128 * 0.10, bonusPaid.getFirst(), 0.006);
    }
}
