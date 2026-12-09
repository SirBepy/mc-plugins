package dev.sirbepy.mc.guild.staff;

import dev.sirbepy.mc.guild.GuildTestBase;
import dev.sirbepy.mc.guild.data.Member;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.io.File;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TitleStatuesTest extends GuildTestBase {

    private static String plain(Component c) {
        return c == null ? null : PlainTextComponentSerializer.plainText().serialize(c);
    }

    @Test
    void statueWearsThePlayersCurrentTitleAndFollowsAChange() {
        UUID id = UUID.randomUUID();
        Member member = store.register(id, "SirBepy", 0L);
        member.setActiveTitle("night-owl");
        TitleStatues statues = new TitleStatues(MockBukkit.createMockPlugin(), store);
        statues.skipDressing(m -> { });
        statues.place(id, new Location(server.addSimpleWorld("hall"), 1.5, 64, 2.5, 90f, 0), 0.0);

        // MockBukkit never reports a chunk's entities as loaded, so the guard tick cannot spawn here;
        // what the statue shows is checked at its source.
        assertEquals("Night Owl", statues.nameOf(id));
        member.setActiveTitle("wanderer");
        assertEquals("Wanderer of Many Lands", statues.nameOf(id));
        member.setActiveTitle(null);
        assertEquals("SirBepy", statues.nameOf(id));
    }

    @Test
    void aStatueKeepsItsLine() {
        UUID id = UUID.randomUUID();
        store.register(id, "Coffie", 0L);
        var plugin = MockBukkit.createMockPlugin();
        TitleStatues statues = new TitleStatues(plugin, store);
        statues.place(id, new Location(server.addSimpleWorld("hall3"), 1.5, 64, 2.5, 0f, 0), 0.0);
        assertTrue(statues.setLine(id, "an arrow in the knee"));
        assertEquals("an arrow in the knee", new TitleStatues(plugin, store).lineOf(id));
    }

    @Test
    void aPlacedStatueIsRememberedAcrossARestart() {
        UUID id = UUID.randomUUID();
        store.register(id, "Coffie", 0L);
        var plugin = MockBukkit.createMockPlugin();
        TitleStatues first = new TitleStatues(plugin, store);
        first.skipDressing(m -> { });
        first.place(id, new Location(server.addSimpleWorld("hall2"), 3.5, 64, 4.5, 0f, 0), 0.25);
        assertTrue(new File(plugin.getDataFolder(), "statues.yml").exists());
        assertEquals(1, new TitleStatues(plugin, store).count());
    }
}
