package dev.sirbepy.mc.almanac.data;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * One player's unique-reward bookkeeping. Kept apart from the pieces on purpose: an admin reset of the
 * collection must not make a delivered reward claimable again, so these flags survive it.
 */
public final class RewardState {

    private final Set<String> pending = new LinkedHashSet<>();
    private final Set<String> delivered = new LinkedHashSet<>();
    private UUID gooseId;
    private long gooseClaimedAt;
    private long eggDay = -1;
    private int eggsSold;
    private final Set<String> blessings = new LinkedHashSet<>();
    private String equippedTitle;
    private String equippedAura;
    private String petSkin;
    private UUID petSkinPet;

    /** False when the reward is already waiting or was already delivered. */
    public boolean queue(String rewardId) {
        return !delivered.contains(rewardId) && pending.add(rewardId);
    }

    public boolean isPending(String rewardId) {
        return pending.contains(rewardId);
    }

    public boolean isDelivered(String rewardId) {
        return delivered.contains(rewardId);
    }

    /** Moves a reward from waiting to delivered; the one and only place a delivery is recorded. */
    public boolean deliver(String rewardId) {
        if (!pending.remove(rewardId)) {
            return false;
        }
        delivered.add(rewardId);
        return true;
    }

    /** Puts a delivered reward back in the queue (admin regrant after a lost item). */
    public void requeue(String rewardId) {
        delivered.remove(rewardId);
        pending.add(rewardId);
    }

    public Set<String> pending() {
        return Collections.unmodifiableSet(pending);
    }

    public Set<String> delivered() {
        return Collections.unmodifiableSet(delivered);
    }

    void restore(Set<String> pendingIds, Set<String> deliveredIds) {
        pending.addAll(pendingIds);
        delivered.addAll(deliveredIds);
    }

    public UUID gooseId() {
        return gooseId;
    }

    public long gooseClaimedAt() {
        return gooseClaimedAt;
    }

    public void setGoose(UUID id, long claimedAt) {
        gooseId = id;
        gooseClaimedAt = claimedAt;
    }

    /** How many golden eggs the player has sold on {@code day} (epoch day); a new day starts at zero. */
    public int eggsSoldOn(long day) {
        return eggDay == day ? eggsSold : 0;
    }

    public void addEggsSold(long day, int count) {
        eggsSold = eggsSoldOn(day) + count;
        eggDay = day;
    }

    long eggDay() {
        return eggDay;
    }

    int eggsSold() {
        return eggsSold;
    }

    void restoreEggs(long day, int sold) {
        eggDay = day;
        eggsSold = sold;
    }

    /** False when the activity's blessing was already granted; the flag survives an admin reset like the rewards do. */
    public boolean grantBlessing(String blessingId) {
        return blessings.add(blessingId);
    }

    public boolean hasBlessing(String blessingId) {
        return blessings.contains(blessingId);
    }

    public Set<String> blessings() {
        return Collections.unmodifiableSet(blessings);
    }

    void restoreBlessings(Set<String> ids) {
        blessings.addAll(ids);
    }

    /** The title the player chose ({@link #NONE} for no title), or null when they never chose. */
    public String equippedTitle() {
        return equippedTitle;
    }

    public void setEquippedTitle(String titleId) {
        equippedTitle = titleId;
    }

    public String equippedAura() {
        return equippedAura;
    }

    public void setEquippedAura(String auraId) {
        equippedAura = auraId;
    }

    /** True once the one-time pet-skin pick was used; it is never reset, so no relog or admin reset re-arms it. */
    public boolean petSkinUsed() {
        return petSkin != null;
    }

    public String petSkin() {
        return petSkin;
    }

    public UUID petSkinPet() {
        return petSkinPet;
    }

    public void usePetSkin(String skin, UUID pet) {
        petSkin = skin;
        petSkinPet = pet;
    }

    void restorePetSkin(String skin, UUID pet) {
        petSkin = skin;
        petSkinPet = pet;
    }

    /** Stored as the chosen title when the player turned their title off, to tell it from "never chose". */
    public static final String NONE = "none";
}
