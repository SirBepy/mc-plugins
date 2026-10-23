package dev.sirbepy.mc.almanac.gui;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.data.PlayerCollection;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.almanac.model.PieceSet;
import dev.sirbepy.mc.core.gui.Icons;
import dev.sirbepy.mc.core.gui.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The /almanac screens: categories, a category's sets, one set's pieces, and everything owned. */
public final class AlmanacMenus {

    public static final int[] CATEGORY_SLOTS = {10, 13, 16};
    public static final int STORAGE_SLOT = 22;
    public static final int PRESTIGE_SLOT = 24;
    public static final int BACK_SLOT = 22;
    public static final int BONUS_SLOT = 4;
    public static final int[] ENTRY_SLOTS = {10, 11, 12, 13, 14, 15, 16};
    public static final int STORAGE_PAGE_SIZE = 45;
    public static final int PREVIOUS_SLOT = 45;
    public static final int STORAGE_BACK_SLOT = 49;
    public static final int NEXT_SLOT = 53;

    private static final TextColor LORE = NamedTextColor.GRAY;
    private static final TextColor HIGHLIGHT = NamedTextColor.GREEN;

    private final AlmanacService service;
    private PrestigeMenus prestige;
    private AlmanacChannel channel;

    /** Set after construction: the prestige menus link back here, so neither can be built first. */
    public void prestige(PrestigeMenus prestige) {
        this.prestige = prestige;
    }

    public AlmanacMenus(AlmanacService service) {
        this.service = service;
    }

    /** Set once by the plugin after the channel registers; null means every player gets the chest. */
    public void channel(AlmanacChannel channel) {
        this.channel = channel;
    }

    /** The mod screen for a player whose client has it, the chest menu otherwise. Only {@code /almanac}
     * itself branches: trading, prestige and the sub-menus stay chest-only. */
    public void open(Player player) {
        if (channel != null && channel.supports(player)) {
            channel.send(player);
            return;
        }
        openChest(player);
    }

    /** Back buttons inside the chest-only menus return here, never to the mod screen. */
    public void openChest(Player player) {
        show(player, main(player));
    }

    private static void show(Player player, Menu menu) {
        player.openInventory(menu.getInventory());
    }

    public Menu main(Player player) {
        Menu menu = new Menu(4, Component.text("Almanac"));
        PlayerCollection owned = service.collection(player.getUniqueId());
        for (int i = 0; i < Category.values().length; i++) {
            Category category = Category.values()[i];
            List<PieceSet> sets = service.catalog().setsOf(category);
            long done = sets.stream().filter(set -> AlmanacService.isComplete(owned, set)).count();
            menu.set(CATEGORY_SLOTS[i], Icons.named(new ItemStack(category.icon()), category.label(), NamedTextColor.GOLD,
                    List.of(done + "/" + sets.size() + " sets complete", piecesLine(owned, sets), "!Click to browse"), LORE, HIGHLIGHT),
                    (shown, click) -> show(player, category(player, category)));
        }
        menu.set(STORAGE_SLOT, Icons.named(new ItemStack(Material.CHEST), "Storage", NamedTextColor.GOLD,
                List.of(owned.counts().size() + " different pieces owned", "!Click to see everything you own"), LORE, HIGHLIGHT),
                (shown, click) -> show(player, storage(player, 0)));
        if (prestige != null && prestige.hasAnything(player.getUniqueId())) {
            menu.set(PRESTIGE_SLOT, Icons.named(new ItemStack(Material.NETHER_STAR), "Titles and Auras", NamedTextColor.GOLD,
                    List.of("Choose the title and aura you wear.", "!Click to open"), LORE, HIGHLIGHT),
                    (shown, click) -> prestige.open(player));
        }
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    public Menu category(Player player, Category category) {
        Menu menu = new Menu(3, Component.text("Almanac: " + category.label()));
        PlayerCollection owned = service.collection(player.getUniqueId());
        List<PieceSet> sets = service.catalog().setsOf(category);
        for (int i = 0; i < sets.size() && i < ENTRY_SLOTS.length; i++) {
            PieceSet set = sets.get(i);
            boolean complete = AlmanacService.isComplete(owned, set);
            ItemStack icon = Icons.named(new ItemStack(set.pieces().get(0).icon()), set.name(),
                    complete ? NamedTextColor.GREEN : NamedTextColor.WHITE,
                    List.of(piecesLine(owned, List.of(set)), complete ? "!Complete: bonus active" : "Bonus: " + set.bonus(),
                            "!Click to open"), LORE, HIGHLIGHT);
            menu.set(ENTRY_SLOTS[i], glint(icon, complete), (shown, click) -> show(player, set(player, set)));
        }
        menu.set(BACK_SLOT, back("Back to the Almanac"), (shown, click) -> show(player, main(player)));
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    public Menu set(Player player, PieceSet set) {
        Menu menu = new Menu(3, Component.text("Almanac: " + set.name()));
        PlayerCollection owned = service.collection(player.getUniqueId());
        boolean complete = AlmanacService.isComplete(owned, set);
        menu.set(BONUS_SLOT, glint(Icons.named(new ItemStack(Material.NETHER_STAR), complete ? "Bonus active" : "Bonus locked",
                complete ? NamedTextColor.GREEN : NamedTextColor.RED,
                List.of(set.bonus(), complete ? "" : "Own every piece to unlock it."), LORE, HIGHLIGHT), complete));
        for (int i = 0; i < set.pieces().size() && i < ENTRY_SLOTS.length; i++) {
            menu.set(ENTRY_SLOTS[i], pieceIcon(set.pieces().get(i), owned));
        }
        menu.set(BACK_SLOT, back("Back to " + set.category().label()),
                (shown, click) -> show(player, category(player, set.category())));
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    public Menu storage(Player player, int page) {
        UUID id = player.getUniqueId();
        PlayerCollection owned = service.collection(id);
        List<Piece> pieces = service.catalog().pieces().stream().filter(piece -> owned.owns(piece.id())).toList();
        int pages = Math.max(1, (pieces.size() + STORAGE_PAGE_SIZE - 1) / STORAGE_PAGE_SIZE);
        int current = Math.max(0, Math.min(page, pages - 1));
        Menu menu = new Menu(6, Component.text("Almanac: Storage (" + (current + 1) + "/" + pages + ")"));
        int from = current * STORAGE_PAGE_SIZE;
        for (int i = 0; i < STORAGE_PAGE_SIZE && from + i < pieces.size(); i++) {
            menu.set(i, pieceIcon(pieces.get(from + i), owned));
        }
        if (current > 0) {
            menu.set(PREVIOUS_SLOT, Icons.named(new ItemStack(Material.ARROW), "Previous page", NamedTextColor.WHITE, List.of(), LORE, HIGHLIGHT),
                    (shown, click) -> show(player, storage(player, current - 1)));
        }
        if (current < pages - 1) {
            menu.set(NEXT_SLOT, Icons.named(new ItemStack(Material.ARROW), "Next page", NamedTextColor.WHITE, List.of(), LORE, HIGHLIGHT),
                    (shown, click) -> show(player, storage(player, current + 1)));
        }
        menu.set(STORAGE_BACK_SLOT, back("Back to the Almanac"), (shown, click) -> show(player, main(player)));
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    private ItemStack pieceIcon(Piece piece, PlayerCollection owned) {
        int count = owned.count(piece.id());
        String tier = piece.tier().key();
        if (count == 0) {
            List<String> hidden = new ArrayList<>(List.of("Not found yet", "Tier: " + tier));
            if (!piece.hint().isEmpty()) {
                hidden.add("Hint: " + piece.hint() + ".");
            }
            return Icons.named(new ItemStack(Material.GRAY_STAINED_GLASS_PANE), piece.name(), NamedTextColor.DARK_GRAY,
                    hidden, LORE, HIGHLIGHT);
        }
        List<String> lore = new ArrayList<>();
        lore.add(piece.description());
        lore.add("Tier: " + tier + (piece.soulbound() ? " (soulbound)" : ""));
        lore.add(count > 1 ? "!Owned: x" + count : "!Owned");
        ItemStack icon = Icons.named(new ItemStack(piece.icon()), piece.name(), piece.tier().color(), lore, LORE, HIGHLIGHT);
        icon.setAmount(Math.min(count, icon.getMaxStackSize()));
        return icon;
    }

    private static String piecesLine(PlayerCollection owned, List<PieceSet> sets) {
        long have = 0;
        long total = 0;
        for (PieceSet set : sets) {
            total += set.pieces().size();
            have += set.pieces().stream().filter(piece -> owned.owns(piece.id())).count();
        }
        return have + "/" + total + " pieces";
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
