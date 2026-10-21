package dev.sirbepy.mc.almanac.trade;

import dev.sirbepy.mc.core.gui.Menu;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One open trade between two players: what each offers, who has confirmed, and each player's own view of it.
 * Offers are only a plan; nothing leaves a collection until {@code AlmanacService.swap} runs at the end.
 */
public final class TradeSession {

    private final UUID first;
    private final UUID second;
    private final Map<UUID, Map<String, Integer>> offers = new HashMap<>();
    private final Set<UUID> confirmed = new HashSet<>();
    private final Map<UUID, Menu> menus = new HashMap<>();
    private final Map<UUID, Integer> pages = new HashMap<>();
    private long lastActivity;
    private boolean ended;

    TradeSession(UUID first, UUID second, long now) {
        this.first = first;
        this.second = second;
        this.lastActivity = now;
        offers.put(first, new LinkedHashMap<>());
        offers.put(second, new LinkedHashMap<>());
    }

    public UUID first() {
        return first;
    }

    public UUID second() {
        return second;
    }

    public UUID partnerOf(UUID player) {
        return player.equals(first) ? second : first;
    }

    public boolean involves(UUID player) {
        return player.equals(first) || player.equals(second);
    }

    public Map<String, Integer> offerOf(UUID player) {
        return Collections.unmodifiableMap(offers.get(player));
    }

    Map<String, Integer> mutableOffer(UUID player) {
        return offers.get(player);
    }

    public boolean isConfirmed(UUID player) {
        return confirmed.contains(player);
    }

    boolean bothConfirmed() {
        return confirmed.contains(first) && confirmed.contains(second);
    }

    void confirm(UUID player) {
        confirmed.add(player);
    }

    /** Any change to either offer voids both confirmations, so nobody agrees to a deal that moved under them. */
    void clearConfirmations() {
        confirmed.clear();
    }

    public int page(UUID player) {
        return pages.getOrDefault(player, 0);
    }

    void setPage(UUID player, int page) {
        pages.put(player, Math.max(0, page));
    }

    public Menu menu(UUID player) {
        return menus.get(player);
    }

    void setMenu(UUID player, Menu menu) {
        menus.put(player, menu);
    }

    long lastActivity() {
        return lastActivity;
    }

    void touch(long now) {
        lastActivity = now;
    }

    boolean isEnded() {
        return ended;
    }

    void end() {
        ended = true;
    }
}
