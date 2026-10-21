package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.data.AlmanacStore;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreTest extends AlmanacTestBase {

    private AlmanacStore freshStore() {
        return new AlmanacStore(new File(dataDir.toFile(), "players"), Logger.getLogger("almanac-test"));
    }

    @Test
    void aCollectionSurvivesARestart() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        service.grant(alice.getUniqueId(), piece("ai_tackle_box"));

        var reloaded = freshStore().get(alice.getUniqueId());

        assertEquals(2, reloaded.count("gt_trowel"));
        assertEquals(1, reloaded.count("ai_tackle_box"));
        assertEquals(0, reloaded.count("gt_seed_pouch"));
    }

    @Test
    void savingLeavesNoTempFileBehind() throws Exception {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        try (var files = Files.list(new File(dataDir.toFile(), "players").toPath())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void quittingSavesAndTheNextReadComesFromDisk() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        store.unload(alice.getUniqueId());
        assertEquals(1, store.get(alice.getUniqueId()).count("gt_trowel"));
    }

    @Test
    void anUnreadableFileIsKeptAndTheCollectionStartsEmpty() throws Exception {
        File players = new File(dataDir.toFile(), "players");
        players.mkdirs();
        Files.writeString(new File(players, alice.getUniqueId() + ".yml").toPath(), "pieces: [unclosed");

        assertEquals(0, freshStore().get(alice.getUniqueId()).counts().size());
        assertTrue(players.list((dir, name) -> name.contains(".corrupt-")).length == 1);
        assertFalse(new File(players, alice.getUniqueId() + ".yml").exists());
    }

    @Test
    void resetEmptiesTheFileToo() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        service.reset(alice.getUniqueId());
        assertEquals(0, freshStore().get(alice.getUniqueId()).counts().size());
    }
}
