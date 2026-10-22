package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.listener.GoldenEggListener;
import dev.sirbepy.mc.almanac.reward.RewardItems;
import org.bukkit.Material;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A Golden Egg is a gold nugget underneath; no recipe may consume it. */
class GoldenEggListenerTest extends AlmanacTestBase {

    private final GoldenEggListener listener = new GoldenEggListener();

    /** A workbench grid holding {@code matrix} whose output slot starts as a gold ingot; reports what is left in it. */
    private AtomicReference<ItemStack> craft(ItemStack[] matrix) {
        AtomicReference<ItemStack> result = new AtomicReference<>(new ItemStack(Material.GOLD_INGOT));
        CraftingInventory grid = (CraftingInventory) Proxy.newProxyInstance(CraftingInventory.class.getClassLoader(),
                new Class<?>[] {CraftingInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getMatrix" -> matrix;
                    case "setResult" -> {
                        result.set((ItemStack) args[0]);
                        yield null;
                    }
                    case "getResult" -> result.get();
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
        listener.onPrepare(new PrepareItemCraftEvent(grid, alice.openInventory(alice.getInventory()), false));
        return result;
    }

    private static ItemStack[] nine(ItemStack stack) {
        ItemStack[] matrix = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            matrix[i] = stack.clone();
        }
        return matrix;
    }

    @Test
    void nineGoldenEggsDoNotCraftAnIngot() {
        assertNull(craft(nine(RewardItems.goldenEgg(1))).get());
    }

    @Test
    void oneEggAmongRealNuggetsStillBlocksTheRecipe() {
        ItemStack[] matrix = nine(new ItemStack(Material.GOLD_NUGGET));
        matrix[4] = RewardItems.goldenEgg(1);
        assertNull(craft(matrix).get());
    }

    @Test
    void plainGoldNuggetsStillCraftAnIngot() {
        assertEquals(Material.GOLD_INGOT, craft(nine(new ItemStack(Material.GOLD_NUGGET))).get().getType());
    }

    @Test
    void holdsEggSeesOnlyTaggedNuggets() {
        assertTrue(GoldenEggListener.holdsEgg(new ItemStack[] {null, RewardItems.goldenEgg(3)}));
        assertFalse(GoldenEggListener.holdsEgg(new ItemStack[] {null, new ItemStack(Material.GOLD_NUGGET)}));
        assertFalse(GoldenEggListener.holdsEgg(null));
    }

    @Test
    void smeltingAnEggIsCancelled() {
        var block = world.getBlockAt(0, 70, 0);
        var egg = new BlockCookEvent(block, RewardItems.goldenEgg(1), new ItemStack(Material.GOLD_INGOT), null);
        listener.onCook(egg);
        assertTrue(egg.isCancelled());

        var plain = new BlockCookEvent(block, new ItemStack(Material.GOLD_NUGGET), new ItemStack(Material.GOLD_INGOT), null);
        listener.onCook(plain);
        assertFalse(plain.isCancelled());
    }
}
