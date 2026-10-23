package dev.sirbepy.mc.minibosses.summon;

import dev.sirbepy.mc.core.gui.Menu;
import dev.sirbepy.mc.minibosses.arena.Arena;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import dev.sirbepy.mc.minibosses.registry.Tier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The right-click summon-item scenarios every Guardian's Discovery listener must pass, written once.
 * A Guardian's fight test builds one of these around its own item, handler and refusal wording and
 * calls the five scenario methods from five {@code @Test}s, so a Guardian that lacks a case shows up
 * as a missing method call rather than a quietly absent test.
 *
 * <p>The held stack is always read back from the player's inventory: MockBukkit hands out a copy from
 * {@code getItemInMainHand()}, so a reference taken before the click says nothing about what was spent.
 */
public final class SummonItemSupport {

    /** The slots {@link TierPicker} puts Normal, Heroic and Mythic in. */
    private static final int[] TIER_SLOTS = {11, 13, 15};

    /** What each refusal says; fragments, so the Guardian's full prose can change around them. */
    public record Hints(String wrongPlace, String notReady, String resting) { }

    private final PlayerMock alice;
    private final WorldMock world;
    private final ArenaRegistry arenas;
    private final String guardianId;
    /** False for a Guardian that may rise at the player's feet while it has no arena. */
    private final boolean needsArena;
    private final SummonCooldown cooldown;
    private final Supplier<ItemStack> newItem;
    private final Consumer<PlayerInteractEvent> use;
    private final IntSupplier bossCount;
    private final Hints hints;

    public SummonItemSupport(PlayerMock alice, WorldMock world, ArenaRegistry arenas, String guardianId,
            boolean needsArena, SummonCooldown cooldown, Supplier<ItemStack> newItem,
            Consumer<PlayerInteractEvent> use, IntSupplier bossCount, Hints hints) {
        this.alice = alice;
        this.world = world;
        this.arenas = arenas;
        this.guardianId = guardianId;
        this.needsArena = needsArena;
        this.cooldown = cooldown;
        this.newItem = newItem;
        this.use = use;
        this.bossCount = bossCount;
        this.hints = hints;
    }

    // --- helpers shared with tests that drive the picker themselves ---

    public static PlayerInteractEvent click(PlayerMock player, WorldMock world, Action action, EquipmentSlot hand,
            ItemStack item) {
        return new PlayerInteractEvent(player, action, item, world.getBlockAt(0, 63, 0), BlockFace.UP, hand);
    }

    public static boolean tierPickerOpen(PlayerMock player) {
        var top = player.getOpenInventory().getTopInventory();
        return top != null && top.getHolder() instanceof Menu;
    }

    /** Everything still queued for {@code player} as one plain string; drains the queue. */
    public static String drainedMessages(PlayerMock player) {
        StringBuilder all = new StringBuilder();
        Component line;
        while ((line = player.nextComponentMessage()) != null) {
            all.append(PlainTextComponentSerializer.plainText().serialize(line)).append('\n');
        }
        return all.toString();
    }

    /** What the player really holds in the main hand, not a copy taken earlier. */
    public static int heldAmount(PlayerMock player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        return held.getType().isAir() ? 0 : held.getAmount();
    }

    /** Fills the main hand with a fresh item and puts Alice somewhere inside the standard test arena. */
    public ItemStack holdNewItem() {
        ItemStack item = newItem.get();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 5, 64, 5));
        return item;
    }

    /**
     * The whole player flow: right-click the held item, then pick {@code tier} in the picker it opens.
     * Does nothing further when the right-click is refused, exactly like a player facing no menu.
     */
    public void summonThroughPicker(Tier tier) {
        alice.closeInventory();
        use.accept(rightClick(EquipmentSlot.HAND, alice.getInventory().getItemInMainHand()));
        if (tierPickerOpen(alice)) {
            Menu menu = (Menu) alice.getOpenInventory().getTopInventory().getHolder();
            menu.click(TIER_SLOTS[tier.ordinal()], ClickType.LEFT);
        }
    }

    private PlayerInteractEvent rightClick(EquipmentSlot hand, ItemStack item) {
        return click(alice, world, Action.RIGHT_CLICK_BLOCK, hand, item);
    }

    private void arenaAroundAlice() {
        arenas.set(Arena.ofCorners(guardianId, world, -10, 60, -10, 20, 80, 20));
    }

    // --- the five scenarios ---

    public void rightClickOpensThePickerWithoutSpendingTheItem() {
        arenaAroundAlice();
        ItemStack item = holdNewItem();
        PlayerInteractEvent click = rightClick(EquipmentSlot.HAND, item);

        use.accept(click);

        assertTrue(click.isCancelled(), "the click must not also place or use the item");
        assertTrue(tierPickerOpen(alice), "right-clicking the item must open the tier picker");
        assertEquals(1, heldAmount(alice), "opening the picker must not spend the item");
        assertEquals(0, bossCount.getAsInt());
    }

    /** A Guardian bound to an arena refuses until one exists; one that may rise anywhere opens the picker. */
    public void rightClickBeforeAnArenaIsSet() {
        ItemStack item = holdNewItem();

        use.accept(rightClick(EquipmentSlot.HAND, item));

        if (needsArena) {
            assertFalse(tierPickerOpen(alice), "this Guardian cannot rise before its arena exists");
            assertTrue(drainedMessages(alice).contains(hints.notReady()));
        } else {
            assertTrue(tierPickerOpen(alice), "this Guardian rises at the player's feet until an arena is set");
        }
        assertEquals(1, heldAmount(alice));
    }

    public void rightClickOutsideTheArenaGivesTheWrongPlaceHint() {
        arenas.set(Arena.ofCorners(guardianId, world, 100, 60, 100, 120, 80, 120));
        ItemStack item = newItem.get();
        alice.getInventory().setItemInMainHand(item);
        alice.teleport(new Location(world, 0, 64, 0));

        use.accept(rightClick(EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen(alice));
        assertTrue(drainedMessages(alice).contains(hints.wrongPlace()));
        assertEquals(1, heldAmount(alice));
    }

    public void rightClickOnCooldownSaysHowLongIsLeft() {
        arenaAroundAlice();
        cooldown.tryConsume(alice.getUniqueId());
        ItemStack item = holdNewItem();

        use.accept(rightClick(EquipmentSlot.HAND, item));

        assertFalse(tierPickerOpen(alice));
        assertTrue(drainedMessages(alice).contains(hints.resting() + " Try again in about"));
    }

    public void onlyAMainHandRightClickOnTheRealItemOpensThePicker() {
        arenaAroundAlice();
        ItemStack item = holdNewItem();

        PlayerInteractEvent offHand = rightClick(EquipmentSlot.OFF_HAND, item);
        use.accept(offHand);
        PlayerInteractEvent leftClick = click(alice, world, Action.LEFT_CLICK_BLOCK, EquipmentSlot.HAND, item);
        use.accept(leftClick);
        PlayerInteractEvent notTheItem = rightClick(EquipmentSlot.HAND, new ItemStack(item.getType()));
        use.accept(notTheItem);

        assertFalse(tierPickerOpen(alice));
        assertFalse(offHand.isCancelled() || leftClick.isCancelled() || notTheItem.isCancelled(),
                "only the real item's main-hand right-click is taken over");
    }
}
