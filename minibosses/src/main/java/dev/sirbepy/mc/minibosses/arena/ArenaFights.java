package dev.sirbepy.mc.minibosses.arena;

import dev.sirbepy.mc.minibosses.engine.EngineKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import java.time.Duration;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Holds a Guardian inside its arena while its fight lasts. Only the Guardian is held: players walk,
 * teleport in and out and keep their own game mode (SirBepy, 2026-12-05). The Guardian is pulled back
 * to the center whenever it gets out, and sinks away when the fight hits {@link #LIMIT_MILLIS}.
 */
public final class ArenaFights implements Listener {

    /** A fight nobody can finish (boss stuck in a wall, everyone gone) must still free the arena. */
    public static final long LIMIT_MILLIS = 60 * 60_000L;

    private record Fight(Arena arena, UUID boss, long startedAt) {
    }

    private final ArenaRegistry arenas;
    private final LongSupplier now;
    private final NamespacedKey previousMode;
    private final NamespacedKey guardianKey;
    private final Map<String, Fight> active = new HashMap<>();
    /** Player to the arena they stand in, so the entry title shows once per visit. */
    private final Map<UUID, String> inside = new HashMap<>();

    public ArenaFights(Plugin plugin, ArenaRegistry arenas, LongSupplier now) {
        this.arenas = arenas;
        this.now = now;
        this.previousMode = new NamespacedKey(plugin, "arena_previous_mode");
        // The same key every Guardian fight tags its boss with.
        this.guardianKey = EngineKeys.guardian(plugin);
    }

    public boolean busy(String guardianId) {
        return active.containsKey(guardianId);
    }

    /**
     * Keeps the dungeon's own mobs out of every registered arena, fight or not (ImMijo, 2026-12-02).
     * Plugin and command spawns pass, which is how the Guardians and their summons arrive.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        // No MOUNT: cancelling a baby minion's jockey chicken discards the Tyrant's minion riding it.
        switch (event.getSpawnReason()) {
            case NATURAL, CHUNK_GEN, SPAWNER, TRIAL_SPAWNER, JOCKEY, PATROL, REINFORCEMENTS, NETHER_PORTAL,
                    SLIME_SPLIT, SILVERFISH_BLOCK, RAID -> {
                if (arenas.all().values().stream().anyMatch(arena -> arena.contains(event.getLocation()))) {
                    event.setCancelled(true);
                }
            }
            default -> {
            }
        }
    }

    private boolean inAnyArena(Location at) {
        return arenas.all().values().stream().anyMatch(arena -> arena.contains(at));
    }

    /** Ops build and repair arenas; everyone else leaves them as built (ImMijo, 2026-12-06). */
    private boolean protectedFrom(Player player, Location at) {
        return !player.hasPermission("minibosses.admin") && inAnyArena(at);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (protectedFrom(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (protectedFrom(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (protectedFrom(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (protectedFrom(event.getPlayer(), event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    /** Explosions (creepers, TNT, the Guardians' own) still hurt, they just leave the arena's blocks alone. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> inAnyArena(block.getLocation()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> inAnyArena(block.getLocation()));
    }

    /**
     * A title with the Guardian's name when a player steps into its arena (ImMijo, 2026-12-06). Only
     * a change of block is looked at, and the set remembers who is already inside so walking about
     * in the arena does not repeat it.
     */
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null || event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        Player player = event.getPlayer();
        Arena in = arenas.all().values().stream().filter(a -> a.contains(event.getTo())).findFirst().orElse(null);
        if (in == null) {
            inside.remove(player.getUniqueId());
        } else if (inside.put(player.getUniqueId(), in.guardianId()) == null) {
            showEntryTitle(player, in);
        }
    }

    // MockBukkit does not record showTitle, so the tests watch the visit state instead.
    boolean isInside(UUID player) {
        return inside.containsKey(player);
    }

    private void showEntryTitle(Player player, Arena in) {
        player.showTitle(Title.title(
                Component.text(arenas.displayName(in.guardianId()), NamedTextColor.DARK_RED),
                Component.text("Arena", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(2), Duration.ofMillis(800))));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        inside.remove(event.getPlayer().getUniqueId());
    }

    /** Starts holding {@code boss} inside {@code arena}. */
    public void start(Arena arena, LivingEntity boss) {
        active.put(arena.guardianId(), new Fight(arena, boss.getUniqueId(), now.getAsLong()));
    }

    private void end(Fight fight) {
        active.remove(fight.arena().guardianId());
    }

    /**
     * Arena fights used to switch players to Adventure and keep the old mode on the player. Anyone a
     * crash left carrying that record gets their mode back on joining.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        var pdc = player.getPersistentDataContainer();
        String mode = pdc.get(previousMode, PersistentDataType.STRING);
        if (mode == null) {
            return;
        }
        pdc.remove(previousMode);
        try {
            player.setGameMode(GameMode.valueOf(mode));
        } catch (IllegalArgumentException e) {
            player.setGameMode(GameMode.SURVIVAL);
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        active.values().stream().filter(f -> f.boss().equals(event.getEntity().getUniqueId())).findFirst()
                .ifPresent(this::end);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBossTeleport(EntityTeleportEvent event) {
        active.values().stream().filter(f -> f.boss().equals(event.getEntity().getUniqueId())).findFirst()
                .ifPresent(fight -> {
                    if (event.getTo() == null || !fight.arena().contains(event.getTo())) {
                        event.setCancelled(true);
                    }
                });
    }

    /** A Guardian still alive in its arena after a restart picks its fight back up. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            String id = entity.getPersistentDataContainer().get(guardianKey, PersistentDataType.STRING);
            if (id == null || busy(id) || !(entity instanceof LivingEntity boss) || boss.isDead()) {
                continue;
            }
            arenas.get(id).filter(arena -> arena.contains(boss.getLocation())).ifPresent(arena -> start(arena, boss));
        }
    }

    /** Run every second: leash each Guardian to its arena, end fights whose Guardian is gone or out of time. */
    public void tick() {
        for (Fight fight : new ArrayList<>(active.values())) {
            Entity boss = Bukkit.getEntity(fight.boss());
            if (!(boss instanceof LivingEntity living) || living.isDead()) {
                end(fight);
                continue;
            }
            if (now.getAsLong() - fight.startedAt() > LIMIT_MILLIS) {
                Bukkit.getPluginManager().callEvent(new GuardianTimedOutEvent(fight.arena().guardianId(), boss.getUniqueId()));
                boss.remove();
                end(fight);
                for (Player player : fight.arena().world().getPlayers()) {
                    if (fight.arena().contains(player.getLocation())) {
                        player.sendMessage(Component.text("An hour has passed. The Guardian sinks back into its sleep.",
                                NamedTextColor.GRAY));
                    }
                }
                continue;
            }
            if (!fight.arena().contains(boss.getLocation())) {
                boss.teleport(fight.arena().center());
            }
        }
    }
}
