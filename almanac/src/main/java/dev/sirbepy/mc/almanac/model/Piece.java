package dev.sirbepy.mc.almanac.model;

import dev.sirbepy.mc.almanac.drop.DropContext;
import org.bukkit.Material;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * One collectible. It is a record in a player's file, never an ItemStack, so it can't be dropped or duped.
 * {@code sources} (crop, catch or baby keys), {@code biomes} (biome groups, see DropContext.biomeGroup) and
 * {@code when} (alternatives, each a set of conditions that must all hold) narrow when it can drop; empty
 * means no restriction.
 */
public record Piece(String id, String name, String description, Category category, String setId, Tier tier,
                    boolean soulbound, Material icon, Set<String> sources, Set<String> biomes, List<Set<Condition>> when) {

    public boolean eligible(DropContext context) {
        if (context.matchesAll()) {
            return true;
        }
        boolean sourceOk = sources.isEmpty() || sources.contains(context.source());
        boolean biomeOk = biomes.isEmpty() || biomes.contains(context.biome());
        boolean timeOk = when.isEmpty() || when.stream().anyMatch(context.active()::containsAll);
        return sourceOk && biomeOk && timeOk;
    }

    /** The time and weather half of the condition, never the source, so a locked piece only hints. Empty when unrestricted. */
    public String hint() {
        return when.stream()
                .map(all -> all.stream().map(Condition::phrase).collect(Collectors.joining(" and ")))
                .collect(Collectors.joining(", or "));
    }
}
