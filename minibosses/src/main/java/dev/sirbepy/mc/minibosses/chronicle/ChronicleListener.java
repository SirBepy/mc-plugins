package dev.sirbepy.mc.minibosses.chronicle;

import dev.sirbepy.mc.guild.events.GuardianDefeatedEvent;
import dev.sirbepy.mc.minibosses.arena.ArenaRegistry;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Everything players touch in the Chronicles: talking to the Chronicler (either body; keeping her
 * unharmed is {@link ChroniclerGuardListener}'s job), the fragment each fighter gets on their
 * first kill of a Guardian, reading a fragment, the discovery biome watcher, and the finished book.
 * Lines are spoken one at a time, {@link #LINE_GAP_TICKS} apart, and a player already mid-speech
 * can't start a second one.
 */
public final class ChronicleListener implements Listener {

    static final long LINE_GAP_TICKS = 50L;

    private final Plugin plugin;
    private final Chronicle chronicle;
    private final ChroniclerNpc npc;
    private final ArenaRegistry arenas;
    private final NamespacedKey fragmentKey;
    private final Set<UUID> speaking = new HashSet<>();

    public ChronicleListener(Plugin plugin, Chronicle chronicle, ChroniclerNpc npc, ArenaRegistry arenas) {
        this.plugin = plugin;
        this.chronicle = chronicle;
        this.npc = npc;
        this.arenas = arenas;
        this.fragmentKey = fragmentKey(plugin);
    }

    private static NamespacedKey fragmentKey(Plugin plugin) {
        return new NamespacedKey(plugin, "chronicle_fragment");
    }

    /** True for a Chronicle fragment; static so the paper guard can ask before any Chronicle exists. */
    public static boolean isFragment(Plugin plugin, ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(fragmentKey(plugin), PersistentDataType.STRING);
    }

    /** The click itself is cancelled by {@link ChroniclerGuardListener}; this only starts the talk. */
    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (npc.isChronicler(event.getRightClicked()) && event.getHand() == EquipmentSlot.HAND) {
            talk(event.getPlayer());
        }
    }

    public void talk(Player player) {
        if (speaking.contains(player.getUniqueId())) {
            return;
        }
        Chronicle.Talk talk = chronicle.talk(player.getUniqueId());
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.6f, 0.8f);
        List<String> lines = new ArrayList<>(talk.lines());
        whereTheHuntedRises(player.getUniqueId()).ifPresent(lines::add);
        speak(player, lines, false, current -> {
            if (talk.finale()) {
                finish(current);
            }
        });
    }

    /**
     * A player who logged off while Thessa spoke the finale still owes nothing but a join: the book
     * is tracked as owed in the progress file, so it is handed over once, on whichever of the end of
     * the speech or the next join comes first.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!speaking.contains(player.getUniqueId())) {
            finish(player);
        }
    }

    private void finish(Player player) {
        if (!chronicle.progress().bookOwed(player.getUniqueId())) {
            return;
        }
        chronicle.progress().setBookOwed(player.getUniqueId(), false);
        player.getInventory().addItem(finishedBook(player)).values()
                .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        String announce = chronicle.text().finale().announce();
        if (!announce.isBlank()) {
            Bukkit.broadcast(Component.text(announce.replace("{player}", player.getName()), npc.color()));
        }
    }

    @SuppressWarnings("deprecation")
    public ItemStack finishedBook(Player player) {
        ChronicleText.Finale finale = chronicle.text().finale();
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        meta.setTitle(finale.bookTitle());
        meta.setAuthor(finale.bookAuthor());
        // Plain-string pages: the story text carries no formatting, and MockBukkit cannot build Component pages.
        meta.addPage(chronicle.bookPages(player.getUniqueId()).toArray(String[]::new));
        book.setItemMeta(meta);
        return book;
    }

    /** {@code /chronicle}: the pages unlocked so far, then where to go next. */
    public void openJournal(Player player) {
        List<String> pages = journalPages(player.getUniqueId());
        if (pages.isEmpty()) {
            player.sendMessage(Component.text("Your chronicle is empty. Someone at the Guild keeps the old stories.",
                    NamedTextColor.GRAY));
            return;
        }
        player.openBook(Book.book(Component.text("Chronicle"), Component.text(npc.name()), components(pages)));
    }

    /** The arena spot gets its own page: the story's objective page may already fill a book page. */
    List<String> journalPages(UUID player) {
        List<String> pages = chronicle.journal(player);
        whereTheHuntedRises(player).ifPresent(pages::add);
        return pages;
    }

    /** Where the Guardian the player is hunting rises; empty without a hunt or a registered arena. */
    private Optional<String> whereTheHuntedRises(UUID player) {
        return chronicle.hunted(player).flatMap(arenas::get).map(arena -> {
            Location at = arena.center();
            String dimension = switch (arena.world().getEnvironment()) {
                case NORMAL -> "the Overworld";
                case NETHER -> "the Nether";
                case THE_END -> "the End";
                default -> arena.world().getName();
            };
            return "The Guardian you hunt rises in " + dimension + " at x " + at.getBlockX() + ", y "
                    + at.getBlockY() + ", z " + at.getBlockZ() + ".";
        });
    }

    private static List<Component> components(List<String> pages) {
        return pages.stream().<Component>map(Component::text).toList();
    }

    @EventHandler
    public void onGuardianDefeated(GuardianDefeatedEvent event) {
        chronicle.chapterFor(event.guardianId()).ifPresent(chapter -> {
            for (UUID id : event.fighterIds()) {
                Player player = Bukkit.getPlayer(id);
                if (player == null || chronicle.stage(id) <= 0 || chronicle.progress().hasFragment(id, chapter.guardian())) {
                    continue;
                }
                player.getInventory().addItem(fragment(chapter)).values()
                        .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
                chronicle.progress().markFragment(id, chapter.guardian());
                player.sendMessage(Component.text("A torn page drifts down from where it fell: "
                        + chapter.fragment().name() + ".", npc.color()).decoration(TextDecoration.ITALIC, true));
            }
        });
    }

    ItemStack fragment(ChronicleText.Chapter chapter) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(chapter.fragment().name(), npc.color()).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(Component.text("Right-click to read. The Chronicler would want to see it.",
                NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(fragmentKey, PersistentDataType.STRING, chapter.guardian());
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onFragmentRead(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)
                || event.getItem() == null || !event.getItem().hasItemMeta()) {
            return;
        }
        String guardian = event.getItem().getItemMeta().getPersistentDataContainer()
                .get(fragmentKey, PersistentDataType.STRING);
        if (guardian == null) {
            return;
        }
        event.setCancelled(true);
        chronicle.chapterFor(guardian).ifPresent(chapter -> event.getPlayer().openBook(Book.book(
                Component.text(chapter.fragment().name()), Component.text("?"),
                components(chapter.fragment().pages()))));
    }

    /** The biome watcher, run on a timer: whoever is seeking a discovery and stands in its biome finds it. */
    public void checkDiscoveries() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!chronicle.seeking(player.getUniqueId()) || speaking.contains(player.getUniqueId())) {
                continue;
            }
            String biome = player.getWorld().getBiome(player.getLocation()).getKey().toString();
            List<String> echo = chronicle.discover(player.getUniqueId(), biome);
            if (!echo.isEmpty()) {
                player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 0.6f);
                speak(player, echo, true, current -> current.sendMessage(Component.text(
                        "Your chronicle has a new page. /chronicle", NamedTextColor.GRAY)));
            }
        }
    }

    /** {@code after} gets the player's current handle: one who rejoined mid-speech is a new object. */
    private void speak(Player player, List<String> lines, boolean echo, Consumer<Player> after) {
        speaking.add(player.getUniqueId());
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            // A rejoin makes a new Player object; the old handle no longer reaches the connection.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Player current = Bukkit.getPlayer(player.getUniqueId());
                if (current != null) {
                    current.sendMessage(echo
                            ? Component.text(line, NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, true)
                            : Component.text(npc.name() + ": ", npc.color()).append(Component.text(line, NamedTextColor.WHITE)));
                }
            }, i * LINE_GAP_TICKS);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            speaking.remove(player.getUniqueId());
            Player current = Bukkit.getPlayer(player.getUniqueId());
            if (current != null) {
                after.accept(current);
            }
        }, Math.max(0, lines.size() - 1) * LINE_GAP_TICKS + 1);
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        npc.removeStrays(event.getEntities().toArray(Entity[]::new));
        if (event.getEntities().stream().anyMatch(npc::isChronicler)) {
            npc.applyVisibilityToAll();
        }
    }
}
