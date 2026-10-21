package dev.sirbepy.mc.almanac.pet;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.data.RewardState;
import dev.sirbepy.mc.almanac.reward.Blessing;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The one-time pet-skin pick the Shepherd of Legends earns. The player picks a variant in the menu (which
 * only arms it, in memory), then right-clicks one of their own tamed pets of that kind. The pick is spent in
 * the same step that applies the variant and is recorded in the player file, so it can't be used twice by
 * relogging, by trading the pet away, or by an admin reset of the collection.
 */
public final class PetSkins {

    /** Written on a skinned pet: the UUID of the player whose pick it spent. */
    public static final NamespacedKey SKINNED = Objects.requireNonNull(NamespacedKey.fromString("almanac:pet_skin"));

    public enum Result { APPLIED, NOT_ARMED, NOT_YOURS, WRONG_KIND }

    private final AlmanacService service;
    private final Map<UUID, PetSkin> armed = new HashMap<>();

    public PetSkins(AlmanacService service) {
        this.service = service;
    }

    /** The blessing is granted and the pick is still unspent. */
    public boolean canPick(UUID player) {
        RewardState state = service.collection(player).rewards();
        return state.hasBlessing(Blessing.BREEDING.id()) && !state.petSkinUsed();
    }

    /** Arms {@code skin} for the player's next pet click; false if they can't pick (not blessed, or already spent). */
    public boolean arm(UUID player, PetSkin skin) {
        if (!canPick(player)) {
            return false;
        }
        armed.put(player, skin);
        return true;
    }

    public PetSkin armed(UUID player) {
        return armed.get(player);
    }

    public void disarm(UUID player) {
        armed.remove(player);
    }

    /** Applies the armed skin to {@code pet} when it is the player's own tamed pet of the right kind. */
    public Result apply(Player player, Entity pet) {
        PetSkin skin = armed.get(player.getUniqueId());
        if (skin == null || !canPick(player.getUniqueId())) {
            return Result.NOT_ARMED;
        }
        if (pet.getType() != skin.type()) {
            return Result.WRONG_KIND;
        }
        if (!(pet instanceof Tameable tameable) || !tameable.isTamed() || !player.getUniqueId().equals(tameable.getOwnerUniqueId())) {
            return Result.NOT_YOURS;
        }
        skin.apply(pet);
        pet.getPersistentDataContainer().set(SKINNED, PersistentDataType.STRING, player.getUniqueId().toString());
        service.collection(player.getUniqueId()).rewards().usePetSkin(skin.id(), pet.getUniqueId());
        service.store().save(player.getUniqueId());
        armed.remove(player.getUniqueId());
        return Result.APPLIED;
    }
}
