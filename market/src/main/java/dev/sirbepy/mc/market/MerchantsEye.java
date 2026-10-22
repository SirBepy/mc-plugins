package dev.sirbepy.mc.market;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/**
 * The Almanac's Merchant's Eye set: a sale at the Fishmonger's [Sell] signs pays an extra share.
 * Essentials pays the sign itself, so like {@link StarterBoost} this reads the balance either side of
 * the click at one of the stall's sign slots and tops up the difference. The bonus lookup is a plain
 * function so this class never touches the Almanac's own classes (a softdepend, absent on some servers).
 */
public final class MerchantsEye implements Listener {

    // The fish stall's id in the generated stalls.yml (server/spawn-market/stalls.mjs).
    static final String FISH_STALL = "fishmonger";

    private final Market market;
    private final Supplier<MarketConfig> config;
    private final Function<Player, Double> balance;
    private final StarterBoost.Payout payout;
    private final ToDoubleFunction<UUID> bonus;
    // Balance just before Essentials handles the click; removed either way so a click never leaks an entry.
    private final Map<UUID, Double> preSaleBalance = new HashMap<>();

    public MerchantsEye(Market market, Supplier<MarketConfig> config, Function<Player, Double> balance,
                        StarterBoost.Payout payout, ToDoubleFunction<UUID> bonus) {
        this.market = market;
        this.config = config;
        this.balance = balance;
        this.payout = payout;
        this.bonus = bonus;
    }

    /**
     * Balance minus debt, null when the balance is unknown. A debtor's sale pays the debt down and leaves the
     * balance where it was, so only this figure moves by the full sale and the bonus can be measured against it.
     * The top-up still goes through the normal deposit, so it pays the debt down first like any other coin.
     */
    static Function<Player, Double> netWorth(Function<Player, Double> balance, Function<Player, Double> debt) {
        return player -> {
            Double coins = balance.apply(player);
            if (coins == null) {
                return null;
            }
            Double owed = debt.apply(player);
            return owed == null ? coins : coins - owed;
        };
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractBefore(PlayerInteractEvent event) {
        if (!isFishSlot(event) || bonus.applyAsDouble(event.getPlayer().getUniqueId()) <= 0) {
            return;
        }
        Double before = balance.apply(event.getPlayer());
        if (before != null) {
            preSaleBalance.put(event.getPlayer().getUniqueId(), before);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteractAfter(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Double before = preSaleBalance.remove(player.getUniqueId());
        if (before == null) {
            return;
        }
        Double after = balance.apply(player);
        double share = bonus.applyAsDouble(player.getUniqueId());
        if (after == null || after <= before || share <= 0) {
            return;
        }
        BigDecimal extra = BigDecimal.valueOf((after - before) * share).setScale(2, RoundingMode.HALF_UP);
        if (extra.signum() <= 0 || !payout.pay(player, extra.doubleValue())) {
            return;
        }
        config.get().messages().send(player, "merchants-eye-sale", Placeholder.unparsed("bonus", PriceList.money(extra)));
    }

    private boolean isFishSlot(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return false;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return false;
        }
        for (Stall stall : market.layout().stalls()) {
            if (!stall.id().equals(FISH_STALL)) {
                continue;
            }
            for (Stall.Slot slot : stall.slots()) {
                if (slot.x() == block.getX() && slot.y() == block.getY() && slot.z() == block.getZ()) {
                    return true;
                }
            }
        }
        return false;
    }
}
