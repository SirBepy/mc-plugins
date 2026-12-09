package dev.sirbepy.mc.guild.staff;

import dev.sirbepy.mc.core.YamlFiles;
import dev.sirbepy.mc.guild.data.GuildStore;
import dev.sirbepy.mc.guild.data.Member;
import dev.sirbepy.mc.guild.fame.Titles;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Seated statues of players at the Guild Hall table ({@code /guildadmin statue place}): a Mannequin in
 * the player's own Mojang skin, named with the title they currently wear (their name when they wear
 * none), riding an invisible stand so its legs bend. Purely decoration: no dialogue, invulnerable and
 * persistent. The guard tick re-creates a missing body and renames it when the title changes, so a
 * statue follows its player's {@code /guild title} choice. Java clients only; Bedrock cannot draw a
 * Mannequin.
 */
public final class TitleStatues implements Listener {

    /** One statue: where it sits, how far above that spot the seat is, and its two recorded bodies. */
    private static final class Statue {
        final UUID player;
        final Location home;
        final double lift;
        UUID mannequin;
        UUID stand;
        String line;

        Statue(UUID player, Location home, double lift) {
            this.player = player;
            this.home = home;
            this.lift = lift;
        }
    }

    private final Plugin plugin;
    private final GuildStore store;
    private final File file;
    private final NamespacedKey marker;
    private final Map<UUID, Statue> statues = new LinkedHashMap<>();
    // MockBukkit can't build a skin profile; tests swap the dressing out.
    private Consumer<Mannequin> noDress = null;

    public TitleStatues(Plugin plugin, GuildStore store) {
        this.plugin = plugin;
        this.store = store;
        this.file = new File(plugin.getDataFolder(), "statues.yml");
        this.marker = new NamespacedKey(plugin, "title-statue");
        load();
    }

    public boolean isStatue(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(marker, PersistentDataType.STRING);
    }

    /** Seats the statue of {@code player} at {@code home}, replacing any earlier one for that player. */
    public void place(UUID player, Location home, double lift) {
        remove(player);
        statues.put(player, new Statue(player, home.clone(), lift));
        save();
        ensure();
    }

    /** What the statue says to whoever right-clicks it; false when that player has no statue. */
    public boolean setLine(UUID player, String line) {
        Statue statue = statues.get(player);
        if (statue == null) {
            return false;
        }
        statue.line = line;
        save();
        return true;
    }

    /** Right-click on a statue: it says its line in chat, in the voice of its current title. */
    @EventHandler
    public void onClick(PlayerInteractEntityEvent event) {
        Entity clicked = event.getRightClicked();
        // The event fires once per hand; answering both made the statue repeat itself.
        if (!isStatue(clicked) || event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
            return;
        }
        for (Statue statue : statues.values()) {
            if (clicked.getUniqueId().equals(statue.mannequin) || clicked.getUniqueId().equals(statue.stand)) {
                event.setCancelled(true);
                if (statue.line != null) {
                    event.getPlayer().sendMessage(displayName(statue.player).append(Component.text(": " + statue.line,
                            NamedTextColor.WHITE)));
                }
                return;
            }
        }
    }

    public boolean remove(UUID player) {
        Statue statue = statues.remove(player);
        if (statue == null) {
            return false;
        }
        discard(statue.mannequin);
        discard(statue.stand);
        save();
        return true;
    }

    public int count() {
        return statues.size();
    }

    /** The guard tick: spawns what is missing, snaps back what moved, renames to the current title. */
    public void ensure() {
        boolean changed = false;
        for (Statue statue : statues.values()) {
            Location home = statue.home;
            World world = home.getWorld();
            if (world == null) {
                continue;
            }
            int cx = home.getBlockX() >> 4, cz = home.getBlockZ() >> 4;
            if (!world.isChunkLoaded(cx, cz) || !world.getChunkAt(cx, cz).isEntitiesLoaded()) {
                continue;
            }
            Location seatSpot = home.clone().add(0, statue.lift, 0);
            ArmorStand seat = entity(statue.stand) instanceof ArmorStand s && !s.isDead() ? s : null;
            if (seat == null) {
                seat = spawnStand(seatSpot);
                statue.stand = seat.getUniqueId();
                changed = true;
            }
            Mannequin mannequin = entity(statue.mannequin) instanceof Mannequin m && !m.isDead() ? m : null;
            if (mannequin == null) {
                mannequin = spawnMannequin(statue, home);
                statue.mannequin = mannequin.getUniqueId();
                changed = true;
            }
            if (!seat.getPassengers().contains(mannequin)) {
                seat.addPassenger(mannequin);
            }
            Component name = displayName(statue.player);
            if (!name.equals(mannequin.customName())) {
                mannequin.customName(name);
            }
            removeStrays(world.getChunkAt(cx, cz).getEntities());
        }
        if (changed) {
            save();
        }
    }

    /** The title the player wears, or their last known name; the Guild store keeps both while they are offline. */
    private Component displayName(UUID player) {
        Member member = store.member(player);
        if (member == null) {
            return Component.text(Bukkit.getOfflinePlayer(player).getName() == null ? "?" : Bukkit.getOfflinePlayer(player).getName(),
                    NamedTextColor.GOLD);
        }
        String title = Titles.name(member.activeTitle());
        return Component.text(title == null ? member.name() : title, NamedTextColor.GOLD);
    }

    private Component subtitle(UUID player) {
        Member member = store.member(player);
        return Component.text(member == null ? "" : member.name(), NamedTextColor.GRAY);
    }

    private void removeStrays(Entity[] entities) {
        for (Entity entity : entities) {
            if (isStatue(entity) && statues.values().stream()
                    .noneMatch(s -> entity.getUniqueId().equals(s.mannequin) || entity.getUniqueId().equals(s.stand))) {
                entity.remove();
            }
        }
    }

    private ArmorStand spawnStand(Location at) {
        return at.getWorld().spawn(at, ArmorStand.class, stand -> {
            stand.setInvisible(true);
            stand.setMarker(true);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setPersistent(true);
            stand.getPersistentDataContainer().set(marker, PersistentDataType.STRING, "stand");
        });
    }

    private Mannequin spawnMannequin(Statue statue, Location at) {
        Mannequin spawned = at.getWorld().spawn(at, Mannequin.class, mannequin -> {
            mannequin.setImmovable(true);
            mannequin.setInvulnerable(true);
            mannequin.setPersistent(true);
            mannequin.setSilent(true);
            mannequin.customName(displayName(statue.player));
            mannequin.setCustomNameVisible(true);
            mannequin.getPersistentDataContainer().set(marker, PersistentDataType.STRING, "mannequin");
        });
        // A profile set inside the spawn callback is reset to the default when the entity is added
        // (Paper 26.3, found with Haru), so the skin goes on afterwards.
        if (noDress != null) {
            noDress.accept(spawned);
        } else {
            spawned.setDescription(subtitle(statue.player));
            // A bare uuid makes the server look the skin up with Mojang; there is no patch here to wipe.
            spawned.setProfile(ResolvableProfile.resolvableProfile().uuid(statue.player).build());
        }
        return spawned;
    }

    private Entity entity(UUID id) {
        return id == null ? null : Bukkit.getEntity(id);
    }

    private void discard(UUID id) {
        Entity entity = entity(id);
        if (entity != null) {
            entity.remove();
        }
    }

    /** The text the statue of {@code player} shows above its head right now. */
    String nameOf(UUID player) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(displayName(player));
    }

    String lineOf(UUID player) {
        Statue statue = statues.get(player);
        return statue == null ? null : statue.line;
    }

    void skipDressing(Consumer<Mannequin> replacement) {
        this.noDress = replacement;
    }

    private void load() {
        YamlConfiguration yaml;
        try {
            yaml = YamlFiles.load(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not read " + file + "; no title statues", e);
            return;
        }
        ConfigurationSection all = yaml.getConfigurationSection("statues");
        if (all == null) {
            return;
        }
        for (String key : all.getKeys(false)) {
            ConfigurationSection s = all.getConfigurationSection(key);
            World world = s == null || s.getString("world") == null ? null : Bukkit.getWorld(s.getString("world"));
            if (world == null) {
                continue;
            }
            UUID player = UUID.fromString(key);
            Statue statue = new Statue(player, new Location(world, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                    (float) s.getDouble("yaw"), 0), s.getDouble("lift"));
            statue.mannequin = s.getString("mannequin") == null ? null : UUID.fromString(s.getString("mannequin"));
            statue.stand = s.getString("stand") == null ? null : UUID.fromString(s.getString("stand"));
            statue.line = s.getString("line");
            statues.put(player, statue);
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Statue s : statues.values()) {
            String path = "statues." + s.player;
            yaml.set(path + ".world", s.home.getWorld().getName());
            yaml.set(path + ".x", s.home.getX());
            yaml.set(path + ".y", s.home.getY());
            yaml.set(path + ".z", s.home.getZ());
            yaml.set(path + ".yaw", (double) s.home.getYaw());
            yaml.set(path + ".lift", s.lift);
            yaml.set(path + ".line", s.line);
            yaml.set(path + ".mannequin", s.mannequin == null ? null : s.mannequin.toString());
            yaml.set(path + ".stand", s.stand == null ? null : s.stand.toString());
        }
        try {
            YamlFiles.saveAtomically(yaml, file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not save " + file, e);
        }
    }
}
