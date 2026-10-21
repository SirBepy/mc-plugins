package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.AlmanacService;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * {@code /almanac claim}: hands over everything waiting in the player's pending list. A reward leaves the
 * list only in the same step that gives it, so a full inventory, a relog or a repeated command can neither
 * lose it nor deliver it twice.
 */
public final class RewardClaims {

    /** {@code given} is false when the item had no room; {@code goose} is set only for the goose reward. */
    public record Delivery(Reward reward, boolean given, GooseKeeper.Outcome goose) {
    }

    private final AlmanacService service;
    private final GooseKeeper geese;

    public RewardClaims(AlmanacService service, GooseKeeper geese) {
        this.service = service;
        this.geese = geese;
    }

    public List<Delivery> claim(Player player) {
        UUID id = player.getUniqueId();
        service.syncRewards(id);
        var state = service.collection(id).rewards();
        List<Delivery> deliveries = new ArrayList<>();
        for (Reward reward : Reward.values()) {
            if (!state.isPending(reward.id())) {
                continue;
            }
            if (reward == Reward.GOLDEN_GOOSE) {
                var outcome = geese.claim(player);
                deliveries.add(new Delivery(reward, outcome.claim() == GooseKeeper.Claim.SPAWNED, outcome));
            } else {
                deliveries.add(giveItem(player, reward));
            }
        }
        if (deliveries.isEmpty() && service.hasSet(id, Reward.GOLDEN_GOOSE.setId())) {
            // Nothing queued, but a Keeper of the Flock may be asking after a goose that went missing.
            var outcome = geese.claim(player);
            deliveries.add(new Delivery(Reward.GOLDEN_GOOSE, outcome.claim() == GooseKeeper.Claim.RECLAIMED, outcome));
        }
        return deliveries;
    }

    private Delivery giveItem(Player player, Reward reward) {
        // Reward items don't stack, so one empty storage slot is exactly the room needed.
        if (Arrays.stream(player.getInventory().getStorageContents()).noneMatch(stack -> stack == null || stack.getType().isAir())) {
            return new Delivery(reward, false, null);
        }
        player.getInventory().addItem(RewardItems.of(reward));
        service.collection(player.getUniqueId()).rewards().deliver(reward.id());
        service.store().save(player.getUniqueId());
        return new Delivery(reward, true, null);
    }
}
