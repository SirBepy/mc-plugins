package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One Guardian's boss bars, a bar per live boss. A bar is built from the boss as it stands, so a boss
 * resumed after a restart gets the same bar a fresh one does, and it goes the moment its fight stops
 * running (see {@code GuardianRuntime.onFightEnded}), so a boss that left the world alive leaves none
 * behind holding its players.
 */
public final class BossBars {

    /** Whoever is this close to a boss is close enough to be in its fight: the radius fighters are counted in. */
    public static final int VIEW_RADIUS = 64;

    private final String name;
    private final BarColor color;
    private record Live(LivingEntity boss, BossBar bar) {
    }

    private final Map<UUID, Live> bars = new ConcurrentHashMap<>();

    public BossBars(String name, BarColor color) {
        this.name = name;
        this.color = color;
    }

    /** Builds the bar for {@code boss} unless it already has one: titled with the tier, filled to its current health, shown to the players near it. */
    public void ensure(LivingEntity boss, Tier tier) {
        bars.computeIfAbsent(boss.getUniqueId(), id -> {
            BossBar bar = Bukkit.createBossBar(name + " (" + tier.displayName() + ")", color, BarStyle.SOLID);
            bar.setProgress(1.0);
            show(bar, boss, boss.getHealth());
            Live live = new Live(boss, bar);
            showToNearby(live);
            return live;
        });
    }

    /**
     * Adds every player now within {@link #VIEW_RADIUS} of a boss, in its world, to that boss's bar. It
     * never removes anyone, so a fighter who steps back keeps the bar. This is what shows a resumed
     * boss's bar (built on enable, with nobody online) to the players who arrive later.
     */
    public void showToNearby() {
        bars.values().forEach(BossBars::showToNearby);
    }

    private static void showToNearby(Live live) {
        for (Player nearby : playersNear(live.boss().getLocation())) {
            if (!live.bar().getPlayers().contains(nearby)) {
                live.bar().addPlayer(nearby);
            }
        }
    }

    /** Every player in {@code at}'s world within {@link #VIEW_RADIUS} of it: the players counted as in a fight there. */
    public static List<Player> playersNear(Location at) {
        List<Player> near = new ArrayList<>();
        for (Player player : at.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(at) <= VIEW_RADIUS * VIEW_RADIUS) {
                near.add(player);
            }
        }
        return near;
    }

    /** Draws {@code health} against the boss's maximum; the damage and regain events fire before the health changes, so callers pass what it will have. */
    public void update(LivingEntity boss, double health) {
        Live live = bars.get(boss.getUniqueId());
        if (live != null) {
            show(live.bar(), boss, health);
        }
    }

    private static void show(BossBar bar, LivingEntity boss, double health) {
        AttributeInstance max = boss.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && max.getValue() > 0) {
            bar.setProgress(Math.max(0, Math.min(1, health / max.getValue())));
        }
    }

    /** Takes the bar off every player and forgets it; a boss with no bar is a no-op. */
    public void drop(UUID boss) {
        Live live = bars.remove(boss);
        if (live != null) {
            live.bar().removeAll();
        }
    }

    /** The bar of a live fight - exposed for tests, which check who it is showing to. */
    public Optional<BossBar> get(UUID boss) {
        return Optional.ofNullable(bars.get(boss)).map(Live::bar);
    }
}
