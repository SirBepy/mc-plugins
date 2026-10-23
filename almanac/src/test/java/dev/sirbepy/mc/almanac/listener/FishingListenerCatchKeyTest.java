package dev.sirbepy.mc.almanac.listener;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The sets.yml vocabulary check reads CATCH_KEYS, so it must be exactly what catchKey can return. */
class FishingListenerCatchKeyTest {

    @Test
    void catchKeysAreExactlyWhatCatchKeyReturnsLowercased() {
        Set<String> returned = new HashSet<>();
        for (Material fish : FishingListener.FISH) {
            returned.add(FishingListener.catchKey(fish).toLowerCase(Locale.ROOT));
        }
        returned.add(FishingListener.catchKey(Material.STICK).toLowerCase(Locale.ROOT));

        assertEquals(FishingListener.CATCH_KEYS, returned);
        assertEquals(Set.of("cod", "salmon", "tropical_fish", "pufferfish", "junk"), FishingListener.CATCH_KEYS);
    }

    @Test
    void anythingThatIsNotOneOfTheFourFishIsJunk() {
        assertEquals(FishingListener.JUNK, FishingListener.catchKey(Material.ENCHANTED_BOOK));
        assertEquals("COD", FishingListener.catchKey(Material.COD));
    }
}
