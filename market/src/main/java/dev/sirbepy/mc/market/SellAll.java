package dev.sirbepy.mc.market;

import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Sell-all on the stalls' [Sell] signs: sneak and right-click a sign to sell every stack of its item in
 * the inventory, instead of one sign's worth (usually a stack) per click. A plain right-click is left
 * to Essentials, so nothing about the normal sale changes.
 *
 * <p>The sign's price is for its {@code amount}, so a sale pays {@code price * count / amount}, the same
 * per-item rate. It pays through the same Vault deposit as every other sale, so a debtor's coins pay the
 * debt down first. The Starter Boost and Merchant's Eye measure the player's balance either side of a
 * click at a sign slot, so this listener registers after them and sells at the same LOW priority: its
 * sale lands inside their window and boosts exactly like a normal sign sale.
 */
public final class SellAll implements Listener {

    private static final BigDecimal MIN_TOTAL = new BigDecimal("0.01");

    private final Market market;
    private final Supplier<MarketConfig> config;
    private final StarterBoost.Payout payout;

    public SellAll(Market market, Supplier<MarketConfig> config, StarterBoost.Payout payout) {
        this.market = market;
        this.config = config;
        this.payout = payout;
    }

    // Deliberately not ignoreCancelled: vanilla marks a sneaking-with-an-item click on a block as
    // cancelled for the block, which is exactly how a player holds the thing they are selling.
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || !event.getPlayer().isSneaking()) {
            return;
        }
        Offer offer = offerAt(event.getClickedBlock());
        if (offer == null) {
            return;
        }
        Material material = Material.matchMaterial(PriceList.vanillaId(offer.item()));
        if (material == null) {
            return;
        }
        // No sign-edit screen, and Essentials (which skips a cancelled click) sells nothing extra.
        event.setCancelled(true);
        sell(event.getPlayer(), offer, material);
    }

    /**
     * Reg's More Foods grows tomatoes as beetroot and relabels every plain beetroot and beetroot seed,
     * so those labelled stacks are what the beetroot signs are for.
     */
    private static boolean isMoreFoodsTomato(ItemStack stack, Material material) {
        String key = material == Material.BEETROOT ? "item.rmf.tomato"
                : material == Material.BEETROOT_SEEDS ? "item.rmf.tomato_seeds" : null;
        if (key == null || stack.getType() != material || !stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        return !meta.hasDisplayName() && !meta.hasEnchants() && meta.hasItemName()
                && meta.itemName() instanceof TranslatableComponent name && name.key().equals(key);
    }

    /** What the sell sign at this block pays, or null when the block is not a live sell sign. */
    private Offer offerAt(Block block) {
        // A sign still showing yesterday's item (the day rolled but the signs aren't rewritten yet) or a
        // broken one must not sell at today's offer for something the sign never advertised.
        if (block == null || !(block.getState() instanceof Sign sign)) {
            return null;
        }
        String shown = PlainTextComponentSerializer.plainText().serialize(sign.getSide(Side.FRONT).line(2));
        for (Stall stall : market.layout().stalls()) {
            List<Offer> offers = market.buying(stall.id());
            for (int i = 0; i < stall.slots().size() && i < offers.size(); i++) {
                Stall.Slot slot = stall.slots().get(i);
                if (slot.x() == block.getX() && slot.y() == block.getY() && slot.z() == block.getZ()) {
                    return offers.get(i).item().equals(shown) ? offers.get(i) : null;
                }
            }
        }
        return null;
    }

    void sell(Player player, Offer offer, Material material) {
        var messages = config.get().messages();
        var item = Placeholder.unparsed("item", PriceList.name(offer.item()));
        PlayerInventory inventory = player.getInventory();
        ItemStack plain = new ItemStack(material);
        int count = 0;
        // Storage only (hotbar and backpack): armor and the offhand are never "stacks to sell".
        // isSimilar to a bare stack, so a named, enchanted or damaged one is left alone.
        Map<Integer, ItemStack> taken = new LinkedHashMap<>();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack != null && (stack.isSimilar(plain) || isMoreFoodsTomato(stack, material))) {
                taken.put(slot, stack);
                count += stack.getAmount();
            }
        }
        BigDecimal total = offer.price().multiply(BigDecimal.valueOf(count))
                .divide(BigDecimal.valueOf(offer.amount()), 2, RoundingMode.HALF_UP);
        if (count == 0 || total.compareTo(MIN_TOTAL) < 0) {
            messages.send(player, "sell-all-none", item);
            return;
        }
        // Taking the stacks out first keeps a deposit listener that touches the inventory from making
        // the removal and the payment cover different stacks; they go back if the economy refuses.
        taken.keySet().forEach(slot -> inventory.setItem(slot, null));
        boolean paid = false;
        try {
            paid = payout.pay(player, total.doubleValue());
        } finally {
            // A deposit listener that throws must not leave the player without items or coins.
            if (!paid) {
                taken.forEach(inventory::setItem);
            }
        }
        if (!paid) {
            messages.send(player, "sell-all-closed");
            return;
        }
        messages.send(player, "sell-all-sold", item, Placeholder.unparsed("amount", String.valueOf(count)),
                Placeholder.unparsed("total", PriceList.money(total)));
    }
}
