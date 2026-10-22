package dev.sirbepy.mc.minibosses.tyrant;

import dev.sirbepy.mc.minibosses.arena.SummonGate;
import dev.sirbepy.mc.minibosses.engine.FightEntities;
import dev.sirbepy.mc.minibosses.registry.Tier;
import dev.sirbepy.mc.minibosses.summon.GuardianSummoner;
import dev.sirbepy.mc.minibosses.summon.SummonCooldown;
import dev.sirbepy.mc.minibosses.summon.TierPicker;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Random;

/**
 * The Ashen Tyrant's discovery/summon hook, the {@code ashen_tyrant.yml} {@code summon-hook}
 * names ({@code ashen_tyrant_discovery}): killing a wild (ordinary, non-boss) Wither Skeleton -
 * the mob that actually spawns inside a real Nether Fortress - has a small chance to drop an Ashen
 * Ember, and right-clicking with the Ember in the main hand opens the {@link TierPicker}; picking a
 * tier spends it to summon the Tyrant at the center of its arena, and not at all until one is set
 * (the {@link SummonGate} decides). {@link TyrantFight#isOurs} tells a wild Wither
 * Skeleton's death apart from a real Tyrant fight ending (both are the same entity type), so a kill
 * credited to the fight itself never also rolls an ember. The shared {@link GuardianSummoner} runs
 * the summon flow; its {@link SummonCooldown} keeps the Ember from being chain-farmed into repeat summons.
 */
public final class TyrantDiscovery implements Listener {

    /** Slightly more generous than the Sentinel's Moss Block roll (0.005): a wild Wither Skeleton
     * kill is a deliberate, sought-out event (you have to go find and fight one in a fortress),
     * not an incidental block break, so a slightly higher rate still keeps it rare without being
     * frustrating to farm for on purpose. */
    public static final double WITHER_SKELETON_DROP_CHANCE = 0.02;
    public static final long COOLDOWN_MILLIS = 30 * 60_000L;

    private final NamespacedKey emberKey;
    private final TyrantFight fight;
    private final Random random;
    private final GuardianSummoner summoner;

    public TyrantDiscovery(JavaPlugin plugin, TyrantFight fight, SummonCooldown cooldown, Random random,
            TierPicker picker, SummonGate gate) {
        this.emberKey = new NamespacedKey(plugin, "ashen_ember");
        this.fight = fight;
        this.random = random;
        this.summoner = new GuardianSummoner(TyrantFight.GUARDIAN_ID, NamedTextColor.RED, this::isEmber,
                picker, gate, cooldown, fight::spawn, new GuardianSummoner.Messages(
                        "The ember gutters out. This is not his ground.",
                        "The ember stays cold. His ground has not been prepared yet.",
                        "The Tyrant still smolders, resting.",
                        "The ashes rise - the Ashen Tyrant awakens!"));
    }

    public ItemStack createEmber() {
        ItemStack item = new ItemStack(Material.FIRE_CHARGE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Ashen Ember", NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("Right-click to wake the Ashen Tyrant.", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(emberKey, PersistentDataType.BOOLEAN, true);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isEmber(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(emberKey, PersistentDataType.BOOLEAN);
    }

    @EventHandler
    public void onWitherSkeletonKilled(EntityDeathEvent event) {
        // A fight entity is the boss's own Bedrock stand-in (also a Wither Skeleton), never a wild one.
        if (!(event.getEntity() instanceof WitherSkeleton skeleton) || fight.isOurs(skeleton) || FightEntities.isTemp(skeleton)) {
            return;
        }
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        if (random.nextDouble() < WITHER_SKELETON_DROP_CHANCE) {
            killer.getInventory().addItem(createEmber());
            killer.sendMessage(Component.text("An ember clings to your blade, still warm with ancient rage...",
                    NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onEmberUsed(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isEmber(item)) {
            return;
        }
        event.setCancelled(true);
        summoner.open(event.getPlayer());
    }

    /** Spends the item in the main hand and summons at {@code tier}; see {@link GuardianSummoner#summon}. */
    public boolean summon(Player player, Tier tier) {
        return summoner.summon(player, tier);
    }
}
