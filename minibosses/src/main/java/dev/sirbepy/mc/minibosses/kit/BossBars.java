package dev.sirbepy.mc.minibosses.kit;

import dev.sirbepy.mc.minibosses.registry.Tier;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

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
    private final Map<UUID, BossBar> bars = new ConcurrentHashMap<>();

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
            for (Player nearby : boss.getWorld().getPlayers()) {
                if (nearby.getLocation().distanceSquared(boss.getLocation()) <= VIEW_RADIUS * VIEW_RADIUS) {
                    bar.addPlayer(nearby);
                }
            }
            return bar;
        });
    }

    /** Draws {@code health} against the boss's maximum; the damage and regain events fire before the health changes, so callers pass what it will have. */
    public void update(LivingEntity boss, double health) {
        BossBar bar = bars.get(boss.getUniqueId());
        if (bar != null) {
            show(bar, boss, health);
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
        BossBar bar = bars.remove(boss);
        if (bar != null) {
            bar.removeAll();
        }
    }

    /** The bar of a live fight - exposed for tests, which check who it is showing to. */
    public Optional<BossBar> get(UUID boss) {
        return Optional.ofNullable(bars.get(boss));
    }
}
