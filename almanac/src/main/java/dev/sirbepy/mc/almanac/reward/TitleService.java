package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.model.SetIds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.UUID;

/**
 * Titles beside a player's name. Phase 2 has one: Master Breeder, shown while the player owns that set.
 * Names doesn't persist prefixes, so this is re-applied on join and whenever the player's pieces change.
 */
public final class TitleService {

    /** Where tags go: the Names plugin's prefix API on a server, nothing when Names is absent. */
    public interface Sink {
        void show(UUID player, Component tag);

        void hide(UUID player);
    }

    private final AlmanacService service;
    private Sink sink;

    public TitleService(AlmanacService service) {
        this.service = service;
    }

    public void attach(Sink sink) {
        this.sink = sink;
    }

    public void refresh(UUID player) {
        if (sink == null) {
            return;
        }
        if (service.hasSet(player, SetIds.MASTER_BREEDER)) {
            sink.show(player, Component.text("[" + service.config().messages().renderPlain("title-master-breeder") + "] ",
                    NamedTextColor.GOLD));
        } else {
            sink.hide(player);
        }
    }
}
