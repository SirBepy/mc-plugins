package dev.sirbepy.mc.minibosses.registry;

/**
 * One {@link Tier}'s stat block for a single Guardian, read from that Guardian's own YAML (mirrors
 * the shape of {@code endfight.reward.TierRewardRow}, but per-Guardian instead of shared: each
 * Guardian picks its own health/damage/loot per tier, there is no approved-defaults table to fall
 * back to here). The attack kit is the Guardian's phase plan, not data in this row. {@code lootTable}
 * is a reference key only, resolved by whichever reward code a later per-Guardian todo writes.
 */
public record GuardianTierRow(double health, double damage, String lootTable) {
}
