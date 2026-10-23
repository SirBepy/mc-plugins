package dev.sirbepy.mc.market;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ItemEmojisTest {

    @Test
    void differentProductsGetDifferentEmojis() {
        assertNotEquals(ItemEmojis.of("carrot"), ItemEmojis.of("diamond"));
        assertEquals("💎", ItemEmojis.of("diamond"));
    }

    @Test
    void logsAndSeedsFallBackBySuffix() {
        assertEquals("🪵", ItemEmojis.of("birch_log"));
        assertEquals("🌱", ItemEmojis.of("wheat_seeds"));
    }

    @Test
    void aShortSignIdGetsItsVanillaItemsEmoji() {
        assertEquals(ItemEmojis.of("torchflower_seeds"), ItemEmojis.of("torchseeds"));
        assertEquals(ItemEmojis.of("wither_skeleton_skull"), ItemEmojis.of("withersskull"));
        assertEquals(ItemEmojis.of("phantom_membrane"), ItemEmojis.of("membrane"));
        assertNotEquals(ItemEmojis.FALLBACK, ItemEmojis.of("membrane"));
    }

    @Test
    void unknownItemsGetTheMoneyBag() {
        assertEquals(ItemEmojis.FALLBACK, ItemEmojis.of("something_new"));
    }
}
