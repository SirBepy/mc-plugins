package dev.sirbepy.mc.market;

import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Merchant's Eye: only a Fishmonger sign sale, only for a player the Almanac says owns the set. */
class MerchantsEyeTest {

    private static final String STALLS = """
            sign-block: spruce_wall_sign
            stalls:
              fishmonger:
                name: Fishmonger
                color: light_blue
                slots:
                  - {x: 5, y: 70, z: 0, facing: north}
                buys:
                  - {item: cod, amount: 64, price: 8}
              lumberjack:
                name: Lumberjack
                color: green
                slots:
                  - {x: 9, y: 70, z: 0, facing: north}
                buys:
                  - {item: oak_log, amount: 64, price: 10}
            """;

    @TempDir
    File dir;

    private ServerMock server;
    private WorldMock world;
    private MerchantsEye eye;
    private Market eyeMarket;
    private MarketConfig eyeConfig;
    private final Map<UUID, Double> balances = new HashMap<>();
    private final List<Double> paid = new ArrayList<>();
    private final Map<UUID, Double> bonuses = new HashMap<>();

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        var yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/config.yml")), StandardCharsets.UTF_8));
        var config = new MarketConfig(yaml);
        Market market = new Market(MarketLayout.from(YamlConfiguration.loadConfiguration(new StringReader(STALLS))),
                new MobHeads(new YamlConfiguration()), () -> config, () -> "day-1", new Random(7),
                new File(dir, "state.yml"), Logger.getLogger("merchants-eye-test"));
        eyeMarket = market;
        eyeConfig = config;
        eye = new MerchantsEye(market, () -> config, p -> balances.get(p.getUniqueId()), (p, amount) -> {
            paid.add(amount);
            balances.merge(p.getUniqueId(), amount, Double::sum);
            return true;
        }, id -> bonuses.getOrDefault(id, 0.0));
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PlayerMock player(double bonus) {
        PlayerMock mock = server.addPlayer();
        balances.put(mock.getUniqueId(), 0.0);
        bonuses.put(mock.getUniqueId(), bonus);
        return mock;
    }

    /** Clicks the sign at x, with Essentials' pay of {@code sale} landing between the two handlers. */
    private void sell(PlayerMock player, int x, double sale) {
        var event = new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, ItemStack.empty(),
                world.getBlockAt(x, 70, 0), BlockFace.NORTH, EquipmentSlot.HAND);
        eye.onInteractBefore(event);
        balances.merge(player.getUniqueId(), sale, Double::sum);
        eye.onInteractAfter(event);
    }

    @Test
    void aFishSaleForAnOwnerPaysTenPercentExtra() {
        PlayerMock owner = player(0.10);
        sell(owner, 5, 8.0);
        assertEquals(List.of(0.8), paid);
        assertTrue(owner.nextMessage().contains("$0.80"));
    }

    @Test
    void aPlayerWithoutTheSetGetsNothing() {
        sell(player(0), 5, 8.0);
        assertTrue(paid.isEmpty());
    }

    @Test
    void anotherStallIsNotAFishSale() {
        sell(player(0.10), 9, 10.0);
        assertTrue(paid.isEmpty());
    }

    @Test
    void aDebtorsSaleThatOnlyPaidDownDebtStillEarnsTheBonus() {
        Map<UUID, Double> debts = new HashMap<>();
        var debtorEye = new MerchantsEye(eyeMarket, () -> eyeConfig,
                MerchantsEye.netWorth(p -> balances.get(p.getUniqueId()), p -> debts.getOrDefault(p.getUniqueId(), 0.0)),
                (p, amount) -> {
                    paid.add(amount);
                    // The debt-first deposit: the amount pays the debt before any of it reaches the balance.
                    double owed = debts.getOrDefault(p.getUniqueId(), 0.0);
                    double toDebt = Math.min(owed, amount);
                    debts.put(p.getUniqueId(), owed - toDebt);
                    balances.merge(p.getUniqueId(), amount - toDebt, Double::sum);
                    return true;
                }, id -> bonuses.getOrDefault(id, 0.0));
        PlayerMock debtor = player(0.10);
        debts.put(debtor.getUniqueId(), 100.0);
        var event = new PlayerInteractEvent(debtor, Action.RIGHT_CLICK_BLOCK, ItemStack.empty(),
                world.getBlockAt(5, 70, 0), BlockFace.NORTH, EquipmentSlot.HAND);
        debtorEye.onInteractBefore(event);
        debts.put(debtor.getUniqueId(), 92.0); // Essentials' 8 coins went to the debt
        debtorEye.onInteractAfter(event);
        assertEquals(List.of(0.8), paid);
        assertEquals(91.2, debts.get(debtor.getUniqueId()), 1e-9, "the bonus pays the debt down too");
        assertEquals(0.0, balances.get(debtor.getUniqueId()), "nothing skipped the debt");
    }

    @Test
    void aClickThatPaidNothingPaysNothing() {
        sell(player(0.10), 5, 0.0);
        assertTrue(paid.isEmpty());
    }
}
