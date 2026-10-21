package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.names.api.NamesApi;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;

import java.util.UUID;

/** Title tags through the Names plugin's prefixes, the same mechanism as Guild's; only loaded when Names is enabled. */
public final class NamesTitleSink implements TitleService.Sink {

    static final String KEY = "almanac-title";
    // Guild's title is 10; this sits left of it so "[Master Breeder] [S-Rank] Name" reads big-to-small.
    static final int PRIORITY = 9;

    private final NamesApi names;

    private NamesTitleSink(NamesApi names) {
        this.names = names;
    }

    /** The sink, or null if Names registered no API. */
    public static TitleService.Sink load(Server server) {
        NamesApi names = server.getServicesManager().load(NamesApi.class);
        return names == null ? null : new NamesTitleSink(names);
    }

    @Override
    public void show(UUID player, Component tag) {
        names.setPrefix(player, KEY, tag, PRIORITY);
    }

    @Override
    public void hide(UUID player) {
        names.removePrefix(player, KEY);
    }
}
