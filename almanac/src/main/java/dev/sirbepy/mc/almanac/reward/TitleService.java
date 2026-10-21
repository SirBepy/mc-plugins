package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.data.RewardState;
import dev.sirbepy.mc.almanac.model.SetIds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Titles beside a player's name: Master Breeder while the player owns that set, plus one title per
 * Archivist's Blessing. One is shown at a time, picked in the prestige menu. Names doesn't persist
 * prefixes, so this is re-applied on join and whenever the player's pieces or choice change.
 */
public final class TitleService {

    /** Where tags go: the Names plugin's prefix API on a server, nothing when Names is absent. */
    public interface Sink {
        void show(UUID player, Component tag);

        void hide(UUID player);
    }

    /** A title the player can wear; {@code id} is what the player file stores. */
    public record Title(String id, String label, NamedTextColor color) {
    }

    public static final String MASTER_BREEDER = "master_breeder";

    private final AlmanacService service;
    private Sink sink;

    public TitleService(AlmanacService service) {
        this.service = service;
    }

    public void attach(Sink sink) {
        this.sink = sink;
    }

    /** Every title the player has earned right now, Master Breeder first. */
    public List<Title> available(UUID player) {
        var messages = service.config().messages();
        List<Title> titles = new ArrayList<>();
        if (service.hasSet(player, SetIds.MASTER_BREEDER)) {
            titles.add(new Title(MASTER_BREEDER, messages.renderPlain("title-master-breeder"), NamedTextColor.GOLD));
        }
        var state = service.collection(player).rewards();
        for (Blessing blessing : Blessing.values()) {
            if (state.hasBlessing(blessing.id())) {
                titles.add(new Title(blessing.titleId(), messages.renderPlain("title-" + blessing.titleId().replace('_', '-')),
                        NamedTextColor.GOLD));
            }
        }
        return titles;
    }

    /** The title being worn, if any: the chosen one when still earned, else Master Breeder when never chosen. */
    public Optional<Title> equipped(UUID player) {
        String chosen = service.collection(player).rewards().equippedTitle();
        if (RewardState.NONE.equals(chosen)) {
            return Optional.empty();
        }
        String wanted = chosen == null ? MASTER_BREEDER : chosen;
        return available(player).stream().filter(title -> title.id().equals(wanted)).findFirst();
    }

    /** Wears {@code titleId} (or no title for {@link RewardState#NONE}); false if the player hasn't earned it. */
    public boolean equip(UUID player, String titleId) {
        if (!RewardState.NONE.equals(titleId) && available(player).stream().noneMatch(title -> title.id().equals(titleId))) {
            return false;
        }
        service.collection(player).rewards().setEquippedTitle(titleId);
        service.store().save(player);
        refresh(player);
        return true;
    }

    public void refresh(UUID player) {
        if (sink == null) {
            return;
        }
        equipped(player).ifPresentOrElse(
                title -> sink.show(player, Component.text("[" + title.label() + "] ", title.color())),
                () -> sink.hide(player));
    }
}
