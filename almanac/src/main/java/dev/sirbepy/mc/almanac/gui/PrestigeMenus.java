package dev.sirbepy.mc.almanac.gui;

import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.data.RewardState;
import dev.sirbepy.mc.almanac.pet.PetSkin;
import dev.sirbepy.mc.almanac.pet.PetSkins;
import dev.sirbepy.mc.almanac.reward.Aura;
import dev.sirbepy.mc.almanac.reward.AuraService;
import dev.sirbepy.mc.almanac.reward.TitleService;
import dev.sirbepy.mc.core.gui.Icons;
import dev.sirbepy.mc.core.gui.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** The Archivist's Blessing screens: choose the title and aura to wear, and spend the one-time pet-skin pick. */
public final class PrestigeMenus {

    public static final int[] TITLE_SLOTS = {10, 11, 12, 13};
    public static final int HIDE_TITLE_SLOT = 15;
    public static final int[] AURA_SLOTS = {19, 20, 21};
    public static final int NO_AURA_SLOT = 24;
    public static final int PET_SKIN_SLOT = 31;
    public static final int BACK_SLOT = 40;
    public static final int[] KIND_SLOTS = {11, 13, 15};
    public static final int[] SKIN_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22};

    private static final TextColor LORE = NamedTextColor.GRAY;
    private static final TextColor HIGHLIGHT = NamedTextColor.GREEN;
    private static final EntityType[] KINDS = {EntityType.WOLF, EntityType.CAT, EntityType.PARROT};

    private final TitleService titles;
    private final AuraService auras;
    private final PetSkins pets;
    private final Announcer announcer;
    private final Supplier<AlmanacMenus> main;
    private final dev.sirbepy.mc.almanac.AlmanacService service;

    public PrestigeMenus(dev.sirbepy.mc.almanac.AlmanacService service, TitleService titles, AuraService auras, PetSkins pets,
                         Announcer announcer, Supplier<AlmanacMenus> main) {
        this.service = service;
        this.titles = titles;
        this.auras = auras;
        this.pets = pets;
        this.announcer = announcer;
        this.main = main;
    }

    public void open(Player player) {
        player.openInventory(prestige(player).getInventory());
    }

    /** True when the player has anything to put in this menu, so the main menu shows its button only then. */
    public boolean hasAnything(UUID player) {
        return !titles.available(player).isEmpty() || !auras.available(player).isEmpty() || pets.canPick(player);
    }

    public Menu prestige(Player player) {
        UUID id = player.getUniqueId();
        Menu menu = new Menu(5, Component.text("Almanac: Titles and Auras"));
        var wornTitle = titles.equipped(id);
        List<TitleService.Title> owned = titles.available(id);
        for (int i = 0; i < owned.size() && i < TITLE_SLOTS.length; i++) {
            TitleService.Title title = owned.get(i);
            boolean worn = wornTitle.isPresent() && wornTitle.get().id().equals(title.id());
            ItemStack icon = Icons.named(new ItemStack(Material.NAME_TAG), title.label(), title.color(),
                    List.of(worn ? "!Wearing" : "!Click to wear"), LORE, HIGHLIGHT);
            menu.set(TITLE_SLOTS[i], glint(icon, worn), (shown, click) -> {
                titles.equip(id, title.id());
                shown.adopt(prestige(player));
            });
        }
        menu.set(HIDE_TITLE_SLOT, Icons.named(new ItemStack(Material.BARRIER), "No title", NamedTextColor.RED,
                List.of("Show no title beside your name"), LORE, HIGHLIGHT), (shown, click) -> {
            titles.equip(id, RewardState.NONE);
            shown.adopt(prestige(player));
        });

        Aura wornAura = auras.equipped(id);
        List<Aura> unlocked = auras.available(id);
        for (int i = 0; i < unlocked.size() && i < AURA_SLOTS.length; i++) {
            Aura aura = unlocked.get(i);
            ItemStack icon = Icons.named(new ItemStack(aura.icon()), aura.label(), NamedTextColor.AQUA,
                    List.of(aura == wornAura ? "!Wearing" : "!Click to wear"), LORE, HIGHLIGHT);
            menu.set(AURA_SLOTS[i], glint(icon, aura == wornAura), (shown, click) -> {
                auras.equip(id, aura.id());
                shown.adopt(prestige(player));
            });
        }
        menu.set(NO_AURA_SLOT, Icons.named(new ItemStack(Material.BARRIER), "No aura", NamedTextColor.RED,
                List.of("Stop the particles"), LORE, HIGHLIGHT), (shown, click) -> {
            auras.equip(id, RewardState.NONE);
            shown.adopt(prestige(player));
        });

        if (pets.canPick(id)) {
            menu.set(PET_SKIN_SLOT, Icons.named(new ItemStack(Material.BONE), "Pet skin", NamedTextColor.GOLD,
                    List.of("Give one of your pets a new coat.", "You can do this only once.", "!Click to choose"), LORE, HIGHLIGHT),
                    (shown, click) -> player.openInventory(kinds(player).getInventory()));
        }
        menu.set(BACK_SLOT, back("Back to the Almanac"), (shown, click) -> main.get().open(player));
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    public Menu kinds(Player player) {
        Menu menu = new Menu(3, Component.text("Almanac: Pet Skin"));
        for (int i = 0; i < KINDS.length; i++) {
            EntityType kind = KINDS[i];
            PetSkin first = PetSkin.of(kind).get(0);
            menu.set(KIND_SLOTS[i], Icons.named(new ItemStack(first.icon()), first.name().replaceFirst("^\\S+ ", ""), NamedTextColor.GOLD,
                    List.of(PetSkin.of(kind).size() + " coats", "!Click to see them"), LORE, HIGHLIGHT),
                    (shown, click) -> player.openInventory(skins(player, kind).getInventory()));
        }
        menu.set(22, back("Back"), (shown, click) -> open(player));
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    public Menu skins(Player player, EntityType kind) {
        Menu menu = new Menu(4, Component.text("Almanac: Pet Skin"));
        List<PetSkin> options = PetSkin.of(kind);
        for (int i = 0; i < options.size() && i < SKIN_SLOTS.length; i++) {
            PetSkin skin = options.get(i);
            menu.set(SKIN_SLOTS[i], Icons.named(new ItemStack(skin.icon()), skin.name(), NamedTextColor.WHITE,
                    List.of("Applies to one pet you own.", "Cosmetic only, and only once.", "!Click to choose"), LORE, HIGHLIGHT),
                    (shown, click) -> choose(player, skin));
        }
        menu.set(31, back("Back"), (shown, click) -> player.openInventory(kinds(player).getInventory()));
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    private void choose(Player player, PetSkin skin) {
        player.closeInventory();
        if (pets.arm(player.getUniqueId(), skin)) {
            announcer.send(player, "pet-skin-armed", Placeholder.unparsed("skin", skin.name()));
        } else {
            announcer.send(player, "pet-skin-unavailable");
        }
    }

    private static ItemStack back(String name) {
        return Icons.named(new ItemStack(Material.ARROW), name, NamedTextColor.WHITE, List.of(), LORE, HIGHLIGHT);
    }

    private static ItemStack glint(ItemStack item, boolean on) {
        if (on) {
            ItemMeta meta = item.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        }
        return item;
    }
}
