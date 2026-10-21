package dev.sirbepy.mc.almanac.reward;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The Almanac's unique items and the PDC tags that mark them and their entities. Items are recognised
 * by their tag, never by name or material, so a renamed or re-skinned copy still counts and a lookalike
 * does not. Base materials are chosen so a pack-less client still sees a sensible item and nothing
 * vanilla happens by accident: paper (no placing), a gold nugget (not throwable like an egg).
 */
public final class RewardItems {

    public static final NamespacedKey ANTLER_HELMET = key("almanac:antler_helmet");
    public static final NamespacedKey GOLDEN_EGG = key("almanac:golden_egg");
    public static final NamespacedKey MONUMENT_ITEM = key("almanac:monument_item");
    /** On the monument's entities: the owner's UUID as a string. */
    public static final NamespacedKey MONUMENT = key("almanac:monument");
    /** On the monument's hitbox: the UUID of its display, so removing one removes the other. */
    public static final NamespacedKey MONUMENT_DISPLAY = key("almanac:monument_display");
    /** On a goose: its owner's UUID as a string. */
    public static final NamespacedKey GOLDEN_GOOSE = key("almanac:golden_goose");
    /** On a goose: epoch millis of its next egg. */
    public static final NamespacedKey NEXT_EGG = key("almanac:next_egg");
    /** On a baby animal: present (1) when it was born shiny. */
    public static final NamespacedKey SHINY = key("almanac:shiny");

    private RewardItems() {
    }

    private static NamespacedKey key(String value) {
        return Objects.requireNonNull(NamespacedKey.fromString(value));
    }

    public static ItemStack antlerHelmet() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setMaxStackSize(1);
        meta.setItemModel(key("claudesmp:almanac/antler_helmet"));
        // Head slot with no asset id: the client draws the item's own model on the head, so the antlers
        // are 3D. Without an explicit slot a fresh meta's equippable would default to HEAD anyway, but
        // the model must be cleared and the sound set deliberately.
        EquippableComponent equippable = meta.getEquippable();
        equippable.setSlot(EquipmentSlot.HEAD);
        equippable.setModel(null);
        equippable.setEquipSound(Sound.ITEM_ARMOR_EQUIP_LEATHER);
        meta.setEquippable(equippable);
        name(meta, "Antlered Helmet", NamedTextColor.GOLD);
        meta.lore(List.of(plain("Keeper of the Herd's crown.", NamedTextColor.GRAY)));
        mark(meta, ANTLER_HELMET);
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack goldenEgg(int amount) {
        ItemStack item = new ItemStack(Material.GOLD_NUGGET, amount);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(key("claudesmp:almanac/golden_egg"));
        name(meta, "Golden Egg", NamedTextColor.GOLD);
        meta.lore(List.of(plain("Sell it with /almanac sell eggs.", NamedTextColor.GRAY)));
        mark(meta, GOLDEN_EGG);
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack monument() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setMaxStackSize(1);
        meta.setItemModel(key("claudesmp:almanac/breeding_monument"));
        name(meta, "Breeding Monument", NamedTextColor.GREEN);
        meta.lore(List.of(plain("Place it on a block. Only you can take it down.", NamedTextColor.GRAY)));
        mark(meta, MONUMENT_ITEM);
        item.setItemMeta(meta);
        return item;
    }

    /** What a reward turns into when claimed as an item; the goose is an entity and has none. */
    public static ItemStack of(Reward reward) {
        return switch (reward) {
            case ANTLER_HELMET -> antlerHelmet();
            case MONUMENT -> monument();
            case GOLDEN_GOOSE -> throw new IllegalArgumentException("The goose is spawned, not given");
        };
    }

    public static boolean isAntlerHelmet(ItemStack item) {
        return tagged(item, ANTLER_HELMET);
    }

    public static boolean isGoldenEgg(ItemStack item) {
        return tagged(item, GOLDEN_EGG);
    }

    public static boolean isMonumentItem(ItemStack item) {
        return tagged(item, MONUMENT_ITEM);
    }

    private static boolean tagged(ItemStack item, NamespacedKey key) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** The owner stored on a monument or goose entity, or null if it isn't one. */
    public static UUID ownerOf(Entity entity, NamespacedKey key) {
        String raw = entity.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static boolean isShiny(Entity entity) {
        return entity.getPersistentDataContainer().has(SHINY, PersistentDataType.BYTE);
    }

    private static void mark(ItemMeta meta, NamespacedKey key) {
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(key, PersistentDataType.BYTE, (byte) 1);
    }

    private static void name(ItemMeta meta, String text, NamedTextColor color) {
        meta.displayName(plain(text, color));
    }

    private static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
