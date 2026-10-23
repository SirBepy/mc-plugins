package dev.sirbepy.mc.almanac.listener;

import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.drop.DropContext;
import dev.sirbepy.mc.almanac.drop.DropEngine;
import dev.sirbepy.mc.almanac.model.Category;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/** Farming: a fully grown crop broken by a player rolls a piece, and Green Thumb may add one item to its drops. */
public final class HarvestListener implements Listener {

    // An allowlist, not "any Ageable": fire, bamboo, kelp and vines are Ageable too and reach max age
    // without any farming, so they would be free rolls.
    private static final Set<Material> CROPS = EnumSet.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART,
            Material.COCOA, Material.SWEET_BERRY_BUSH, Material.TORCHFLOWER_CROP, Material.PITCHER_CROP);

    /** The farming source keys sets.yml may name: every crop above, lowercased as DropContext stores it. */
    public static final Set<String> CROP_KEYS = CROPS.stream()
            .map(crop -> crop.name().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());

    private final AlmanacService service;
    private final DropEngine engine;
    private final Announcer announcer;
    private final Random random;

    public HarvestListener(AlmanacService service, DropEngine engine, Announcer announcer, Random random) {
        this.service = service;
        this.engine = engine;
        this.announcer = announcer;
        this.random = random;
    }

    /** The drop roll. MONITOR, so a protection plugin that cancels the break has already had its say. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!countsAsFarming(player, event.getBlock().getType(), event.getBlock().getBlockData())) {
            return;
        }
        DropContext context = DropContext.of(event.getBlock().getLocation(), event.getBlock().getType().name());
        engine.roll(player.getUniqueId(), Category.FARMING, context).ifPresent(grant -> announcer.announce(player, grant));
    }

    /** Runs in the same break, so the extra item is part of that harvest's drop list and can't loop. */
    @EventHandler(ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent event) {
        Player player = event.getPlayer();
        var state = event.getBlockState();
        if (!countsAsFarming(player, state.getType(), state.getBlockData())) {
            return;
        }
        double chance = service.greenThumbChance(player.getUniqueId());
        if (chance <= 0 || random.nextDouble() >= chance) {
            return;
        }
        for (Item drop : event.getItems()) {
            ItemStack stack = drop.getItemStack();
            if (stack.getAmount() < stack.getMaxStackSize()) {
                stack.setAmount(stack.getAmount() + 1);
                drop.setItemStack(stack);
                return;
            }
        }
    }

    private static boolean countsAsFarming(Player player, Material type, org.bukkit.block.data.BlockData data) {
        // Creative breaks drop nothing and cost nothing, so they would be free rolls.
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) {
            return false;
        }
        return CROPS.contains(type) && data instanceof Ageable crop && crop.getAge() == crop.getMaximumAge();
    }
}
