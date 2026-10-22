package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves the Ashen Tyrant's {@code GuardianTierRow.lootTable()} reference key into real drops,
 * same shape and same deliberate simplification as {@code sentinel.SentinelLoot}: every kill drops the
 * Ashen Core relic at a flat 100% rate, plus filler scaled by tier. Heroic and Mythic also drop
 * {@link Sigils}, the tokens that rank the Core up: Heroic one Ashen Sigil, Mythic two Ashen Sigils
 * plus one Mythic Ashen Sigil.
 */
public final class TyrantLoot {

    private final AshenCore ashenCore;
    private final RelicRanks ranks;
    private final Sigils sigils;

    public TyrantLoot(AshenCore ashenCore, RelicRanks ranks, Sigils sigils) {
        this.ashenCore = ashenCore;
        this.ranks = ranks;
        this.sigils = sigils;
    }

    public List<ItemStack> forTier(Tier tier) {
        List<ItemStack> drops = new ArrayList<>();
        // Stamped so a fresh drop shows "Rank I" in its lore like every later rank does.
        drops.add(ranks.withRank(ashenCore.create(), 1));
        int scale = tier.ordinal() + 1;
        drops.add(new ItemStack(Material.GOLD_INGOT, 4 * scale));
        drops.add(new ItemStack(Material.NETHER_BRICK, 8 * scale));
        if (tier == Tier.HEROIC) {
            drops.add(sigils.create(TyrantFight.GUARDIAN_ID, Tier.HEROIC, 1));
        } else if (tier == Tier.MYTHIC) {
            drops.add(sigils.create(TyrantFight.GUARDIAN_ID, Tier.HEROIC, 2));
            drops.add(sigils.create(TyrantFight.GUARDIAN_ID, Tier.MYTHIC, 1));
        }
        return drops;
    }
}
