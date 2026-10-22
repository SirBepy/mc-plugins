package dev.sirbepy.mc.minibosses.sovereign;

import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.relic.RelicRanks;
import dev.sirbepy.mc.minibosses.relic.Sigils;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves the Void Sovereign's {@code GuardianTierRow.lootTable()} reference key into real drops, same
 * shape and same deliberate simplification as {@code sentinel.SentinelLoot}/{@code tyrant.TyrantLoot}:
 * every kill drops the Hollow Crown relic at a flat 100% rate, plus filler scaled by tier. Heroic and
 * Mythic also drop {@link Sigils}, the tokens that rank the Crown up: Heroic one Void Sigil, Mythic two
 * Void Sigils plus one Mythic Void Sigil.
 */
public final class SovereignLoot {

    private final HollowCrown hollowCrown;
    private final RelicRanks ranks;
    private final Sigils sigils;

    public SovereignLoot(HollowCrown hollowCrown, RelicRanks ranks, Sigils sigils) {
        this.hollowCrown = hollowCrown;
        this.ranks = ranks;
        this.sigils = sigils;
    }

    public List<ItemStack> forTier(Tier tier) {
        List<ItemStack> drops = new ArrayList<>();
        // Stamped so a fresh drop shows "Rank I" in its lore like every later rank does.
        drops.add(ranks.withRank(hollowCrown.create(), 1));
        int scale = tier.ordinal() + 1;
        drops.add(new ItemStack(Material.ENDER_PEARL, 4 * scale));
        drops.add(new ItemStack(Material.END_STONE, 8 * scale));
        if (tier == Tier.HEROIC) {
            drops.add(sigils.create(SovereignFight.GUARDIAN_ID, Tier.HEROIC, 1));
        } else if (tier == Tier.MYTHIC) {
            drops.add(sigils.create(SovereignFight.GUARDIAN_ID, Tier.HEROIC, 2));
            drops.add(sigils.create(SovereignFight.GUARDIAN_ID, Tier.MYTHIC, 1));
        }
        return drops;
    }
}
