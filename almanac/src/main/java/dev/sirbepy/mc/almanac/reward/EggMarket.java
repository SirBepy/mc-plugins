package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.core.econ.VaultEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.function.LongSupplier;

/**
 * {@code /almanac sell eggs}: golden eggs for coins, capped per player per UTC day. The deposit goes
 * through Vault, so a player in debt has it paid to the debt first with no special case here.
 */
public final class EggMarket {

    public enum Result { SOLD, NONE, CAPPED, NO_ECONOMY }

    /** {@code left} is how many more eggs the player may sell today. */
    public record Sale(Result result, int count, double coins, int left) {
    }

    private static final long DAY_MILLIS = 86_400_000L;

    private final AlmanacService service;
    private final LongSupplier clock;

    public EggMarket(AlmanacService service, LongSupplier clock) {
        this.service = service;
        this.clock = clock;
    }

    public Sale sell(Player player) {
        var config = service.config();
        var state = service.collection(player.getUniqueId()).rewards();
        long day = clock.getAsLong() / DAY_MILLIS;
        int allowed = config.eggDailyCap() - state.eggsSoldOn(day);
        if (allowed <= 0) {
            return new Sale(Result.CAPPED, 0, 0, 0);
        }
        PlayerInventory inventory = player.getInventory();
        int held = 0;
        for (ItemStack stack : inventory.getContents()) {
            if (RewardItems.isGoldenEgg(stack)) {
                held += stack.getAmount();
            }
        }
        int count = Math.min(held, allowed);
        if (count == 0) {
            return new Sale(Result.NONE, 0, 0, allowed);
        }
        Economy economy = VaultEconomy.find(Bukkit.getServer());
        if (economy == null) {
            return new Sale(Result.NO_ECONOMY, 0, 0, allowed);
        }
        double coins = count * config.eggPrice();
        // Pay before taking the eggs: a failed deposit then costs the player nothing.
        if (!economy.depositPlayer(player, coins).transactionSuccess()) {
            return new Sale(Result.NO_ECONOMY, 0, 0, allowed);
        }
        take(inventory, count);
        state.addEggsSold(day, count);
        service.store().save(player.getUniqueId());
        return new Sale(Result.SOLD, count, coins, allowed - count);
    }

    private static void take(PlayerInventory inventory, int count) {
        int left = count;
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length && left > 0; slot++) {
            ItemStack stack = contents[slot];
            if (!RewardItems.isGoldenEgg(stack)) {
                continue;
            }
            int taken = Math.min(left, stack.getAmount());
            left -= taken;
            if (taken == stack.getAmount()) {
                inventory.setItem(slot, null);
            } else {
                stack.setAmount(stack.getAmount() - taken);
            }
        }
    }
}
