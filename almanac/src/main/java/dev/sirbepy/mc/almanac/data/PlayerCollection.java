package dev.sirbepy.mc.almanac.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** What one player owns: piece id to how many copies. A piece owned once counts toward its set. */
public final class PlayerCollection {

    private final UUID id;
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private final RewardState rewards = new RewardState();

    public PlayerCollection(UUID id) {
        this.id = id;
    }

    public UUID id() {
        return id;
    }

    public RewardState rewards() {
        return rewards;
    }

    public int count(String pieceId) {
        return counts.getOrDefault(pieceId, 0);
    }

    public boolean owns(String pieceId) {
        return count(pieceId) > 0;
    }

    /** Returns the new count. */
    public int add(String pieceId) {
        return counts.merge(pieceId, 1, Integer::sum);
    }

    void put(String pieceId, int count) {
        if (count > 0) {
            counts.put(pieceId, count);
        }
    }

    public void clear() {
        counts.clear();
    }

    public Map<String, Integer> counts() {
        return Collections.unmodifiableMap(counts);
    }
}
