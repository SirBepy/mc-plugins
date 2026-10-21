package dev.sirbepy.mc.almanac.reward;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.data.RewardState;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Archivist's Blessing auras. Only players who actually wear one are in {@code active}, so a tick costs
 * one lookup per aura wearer and nothing for everyone else. Which aura a player wears is stored in their
 * file; {@link #refresh} loads it on join, and {@link #forget} drops it on quit.
 */
public final class AuraService {

    private final AlmanacService service;
    private final BiConsumer<Player, Aura> emitter;
    private final Map<UUID, Aura> active = new HashMap<>();

    public AuraService(AlmanacService service) {
        this(service, (player, aura) -> aura.emit(player.getWorld(), player.getLocation()));
    }

    /** {@code emitter} is a seam so tests can count puffs; the server draws particles. */
    public AuraService(AlmanacService service, BiConsumer<Player, Aura> emitter) {
        this.service = service;
        this.emitter = emitter;
    }

    /** Every aura the player's blessings unlocked. */
    public List<Aura> available(UUID player) {
        RewardState state = service.collection(player).rewards();
        List<Aura> auras = new ArrayList<>();
        for (Blessing blessing : Blessing.values()) {
            if (state.hasBlessing(blessing.id())) {
                auras.add(blessing.aura());
            }
        }
        return auras;
    }

    /** The aura the player wears: the chosen one, if their blessings still unlock it. */
    public Aura equipped(UUID player) {
        String chosen = service.collection(player).rewards().equippedAura();
        return Aura.byId(chosen == null ? "" : chosen).filter(aura -> available(player).contains(aura)).orElse(null);
    }

    /** Wears {@code auraId} (or none for {@link RewardState#NONE}); false if the player hasn't unlocked it. */
    public boolean equip(UUID player, String auraId) {
        if (!RewardState.NONE.equals(auraId) && Aura.byId(auraId).filter(aura -> available(player).contains(aura)).isEmpty()) {
            return false;
        }
        service.collection(player).rewards().setEquippedAura(auraId);
        service.store().save(player);
        refresh(player);
        return true;
    }

    /** Re-reads a player's stored choice into the tick set; call on join and after any change. */
    public void refresh(UUID player) {
        Aura aura = equipped(player);
        if (aura == null) {
            active.remove(player);
        } else {
            active.put(player, aura);
        }
    }

    public void forget(UUID player) {
        active.remove(player);
    }

    public int wearers() {
        return active.size();
    }

    public void tick() {
        for (Map.Entry<UUID, Aura> entry : Map.copyOf(active).entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) {
                active.remove(entry.getKey());
            } else if (player.getGameMode() != GameMode.SPECTATOR && !player.isInvisible()) {
                emitter.accept(player, entry.getValue());
            }
        }
    }
}
