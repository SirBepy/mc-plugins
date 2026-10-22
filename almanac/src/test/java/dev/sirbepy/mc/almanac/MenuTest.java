package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.model.Category;
import dev.sirbepy.mc.core.gui.Menu;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuTest extends AlmanacTestBase {

    private AlmanacMenus menus;

    @BeforeEach
    void setUpMenus() {
        menus = new AlmanacMenus(service);
    }

    private static String name(ItemStack item) {
        var display = item.getItemMeta().displayName();
        return display == null ? "" : PlainTextComponentSerializer.plainText().serialize(display);
    }

    private static String lore(ItemStack item) {
        StringBuilder out = new StringBuilder();
        item.getItemMeta().lore().forEach(line -> out.append(PlainTextComponentSerializer.plainText().serialize(line)).append('\n'));
        return out.toString();
    }

    private static String title(Menu menu) {
        return PlainTextComponentSerializer.plainText().serialize(menu.title());
    }

    private Menu shown() {
        return (Menu) alice.getOpenInventory().getTopInventory().getHolder();
    }

    @Test
    void theMainPageListsEveryCategoryWithItsProgress() {
        giveSet(alice, "green_thumb");
        Menu menu = menus.main(alice);
        for (int i = 0; i < Category.values().length; i++) {
            assertEquals(Category.values()[i].label(), name(menu.getInventory().getItem(AlmanacMenus.CATEGORY_SLOTS[i])));
        }
        String farming = lore(menu.getInventory().getItem(AlmanacMenus.CATEGORY_SLOTS[0]));
        assertTrue(farming.contains("1/4 sets complete"), farming);
        assertTrue(farming.contains("4/18 pieces"), farming);
    }

    @Test
    void clickingACategoryOpensItsSetsAndBackReturns() {
        Menu main = menus.main(alice);
        main.click(AlmanacMenus.CATEGORY_SLOTS[0], ClickType.LEFT);

        assertEquals("Almanac: Farming", title(shown()));
        assertEquals("Green Thumb", name(shown().getInventory().getItem(AlmanacMenus.ENTRY_SLOTS[0])));
        assertEquals(4, java.util.stream.IntStream.of(AlmanacMenus.ENTRY_SLOTS).filter(s -> shown().getInventory().getItem(s).getType() != Material.BLACK_STAINED_GLASS_PANE).count());

        shown().click(AlmanacMenus.BACK_SLOT, ClickType.LEFT);
        assertEquals("Almanac", title(shown()));
    }

    @Test
    void aCompleteSetIsMarkedAndAnIncompleteOneShowsItsBonus() {
        giveSet(alice, "green_thumb");
        Menu menu = menus.category(alice, Category.FARMING);
        assertTrue(lore(menu.getInventory().getItem(AlmanacMenus.ENTRY_SLOTS[0])).contains("Complete"));
        assertTrue(lore(menu.getInventory().getItem(AlmanacMenus.ENTRY_SLOTS[1])).contains("Bonus:"));
    }

    @Test
    void theSetPageShowsOwnedPiecesAndMissingOnesApart() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        Menu menu = menus.set(alice, set("green_thumb"));

        ItemStack owned = menu.getInventory().getItem(AlmanacMenus.ENTRY_SLOTS[0]);
        assertEquals(Material.IRON_SHOVEL, owned.getType());
        assertEquals("Worn Trowel", name(owned));
        assertTrue(lore(owned).contains("Owned: x2"));

        ItemStack missing = menu.getInventory().getItem(AlmanacMenus.ENTRY_SLOTS[1]);
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, missing.getType());
        assertTrue(lore(missing).contains("Not found yet"));
        assertEquals("Bonus locked", name(menu.getInventory().getItem(AlmanacMenus.BONUS_SLOT)));
    }

    @Test
    void completingTheSetUnlocksTheBonusIcon() {
        giveSet(alice, "green_thumb");
        Menu menu = menus.set(alice, set("green_thumb"));
        assertEquals("Bonus active", name(menu.getInventory().getItem(AlmanacMenus.BONUS_SLOT)));
    }

    @Test
    void storageListsOnlyWhatIsOwned() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        service.grant(alice.getUniqueId(), piece("ai_tackle_box"));
        Menu menu = menus.storage(alice, 0);
        assertEquals("Worn Trowel", name(menu.getInventory().getItem(0)));
        assertEquals("Tackle Box", name(menu.getInventory().getItem(1)));
        assertEquals(Material.BLACK_STAINED_GLASS_PANE, menu.getInventory().getItem(2).getType());
    }

    @Test
    void anOutOfRangeStoragePageIsClampedToTheLastOne() {
        catalog.pieces().forEach(piece -> service.grant(alice.getUniqueId(), piece));
        Menu menu = menus.storage(alice, 7);
        assertEquals("Almanac: Storage (2/2)", title(menu));
        assertNotNull(menu.getInventory().getItem(0));
    }

}
