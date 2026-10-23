package dev.sirbepy.mc.minibosses.summon;

import dev.sirbepy.mc.minibosses.arena.SummonGate;
import dev.sirbepy.mc.minibosses.engine.GuardianSpawner;
import dev.sirbepy.mc.minibosses.registry.Tier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;
import java.util.logging.Logger;
import java.util.function.Predicate;

/**
 * The summon flow every Guardian's discovery item shares: refuse on cooldown or outside the arena
 * rules, open the {@link TierPicker}, and on a pick spend the item and raise the boss. Each
 * Discovery listener keeps only its item and its drop roll, so a fix to this flow (the arena gate
 * in 1ef99ed had to be made three times) is made once.
 */
public final class GuardianSummoner {

    /** What the player is told; each Guardian words these in its own voice. */
    public record Messages(String wrongPlace, String notReady, String resting, String risen) { }

    private final String guardianId;
    private final NamedTextColor color;
    private final Predicate<ItemStack> isItem;
    private final TierPicker picker;
    private final SummonGate gate;
    private final SummonCooldown cooldown;
    private final GuardianSpawner spawner;
    private final Messages messages;
    private final Logger log;

    public GuardianSummoner(String guardianId, NamedTextColor color, Predicate<ItemStack> isItem, TierPicker picker,
            SummonGate gate, SummonCooldown cooldown, GuardianSpawner spawner, Messages messages, Logger log) {
        this.guardianId = guardianId;
        this.color = color;
        this.isItem = isItem;
        this.picker = picker;
        this.gate = gate;
        this.cooldown = cooldown;
        this.spawner = spawner;
        this.messages = messages;
        this.log = log;
    }

    /** Opens the tier picker unless the summon would be refused anyway; the item is not spent here. */
    public void open(Player player) {
        if (refuseOnCooldown(player) || where(player).isEmpty()) {
            return;
        }
        picker.open(player, guardianId, color, tier -> summon(player, tier));
    }

    /** Spends the item in the main hand and summons at {@code tier}. Everything is checked again
     * here because the tier picker was open in between: the item may have moved, another summon
     * may have started the cooldown, and a forged click must not reach a locked tier. The boss is
     * spawned before anything is spent: a Guardian whose definition failed to load comes back
     * empty, and the player must keep the item and the cooldown then. */
    public boolean summon(Player player, Tier tier) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!isItem.test(item) || !picker.unlocked(player.getUniqueId(), guardianId, tier)
                || refuseOnCooldown(player)) {
            return false;
        }
        Optional<Location> at = where(player);
        if (at.isEmpty()) {
            return false;
        }
        Optional<LivingEntity> boss = spawner.spawn(at.get(), tier);
        if (boss.isEmpty()) {
            log.warning("Guardian " + guardianId + " could not be spawned for " + player.getName()
                    + "; the summon item was kept. Check that its definition loaded.");
            player.sendMessage(Component.text("Nothing answers. Your item is kept; tell an admin if this repeats.",
                    NamedTextColor.GRAY));
            return false;
        }
        cooldown.tryConsume(player.getUniqueId());
        item.subtract();
        gate.risen(guardianId, boss.get());
        player.sendMessage(Component.text(messages.risen(), color));
        return true;
    }

    private Optional<Location> where(Player player) {
        return gate.where(player, guardianId, messages.wrongPlace(), messages.notReady());
    }

    private boolean refuseOnCooldown(Player player) {
        long left = cooldown.remainingMillis(player.getUniqueId());
        if (left <= 0) {
            return false;
        }
        player.sendMessage(Component.text(messages.resting() + " Try again in about "
                + (left / 60_000L + 1) + " minute(s).", NamedTextColor.GRAY));
        return true;
    }
}
