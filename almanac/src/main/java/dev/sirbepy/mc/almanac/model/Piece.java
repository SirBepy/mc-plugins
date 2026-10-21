package dev.sirbepy.mc.almanac.model;

import org.bukkit.Material;

/** One collectible. It is a record in a player's file, never an ItemStack, so it can't be dropped or duped. */
public record Piece(String id, String name, String description, Category category, String setId, Tier tier,
                    boolean soulbound, Material icon) {
}
