package dev.sirbepy.mc.almanac.trade;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.Announcer;
import dev.sirbepy.mc.almanac.model.Piece;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Trade requests and sessions. Everything runs on the main thread, one event at a time, so the rules below
 * need no lock: a player is in at most one session, a request is one outgoing slot per player (a new one
 * replaces the old), and a pair's wait is only started by a swap that really happened. A trade that is
 * cancelled, times out, loses a player or fails its final check changes nothing and starts no wait.
 */
public final class TradeManager {

    /** What a {@code /almanac trade <player>} did, for tests and for the command. */
    public enum Outcome { OPENED, SENT, ALREADY_SENT, SELF, BUSY_SELF, BUSY_OTHER, COOLDOWN, SAME_IP }

    private enum Ending { CANCELLED, TIMED_OUT, FAILED }

    /** The most distinct pieces one side can put up, as many as the menu has offer slots. */
    public static final int MAX_OFFERED = TradeMenus.OFFER_SLOTS;

    private record Request(UUID to, long expiresAt) {
    }

    private final AlmanacService service;
    private final TradeLedger ledger;
    private final Announcer announcer;
    private final LongSupplier clock;
    private final Function<Player, String> addressOf;
    private final TradeMenus menus;
    private final Map<UUID, Request> requests = new HashMap<>();
    private final Map<UUID, TradeSession> sessions = new HashMap<>();

    /** {@code addressOf} is a seam: the IP the player connected from, or null when unknown. */
    public TradeManager(AlmanacService service, TradeLedger ledger, Announcer announcer, LongSupplier clock,
                        Function<Player, String> addressOf) {
        this.service = service;
        this.ledger = ledger;
        this.announcer = announcer;
        this.clock = clock;
        this.addressOf = addressOf;
        this.menus = new TradeMenus(service, this);
    }

    public static String addressOf(Player player) {
        var address = player.getAddress();
        return address == null || address.getAddress() == null ? null : address.getAddress().getHostAddress();
    }

    public TradeSession sessionOf(UUID player) {
        return sessions.get(player);
    }

    public boolean hasRequest(UUID from, UUID to) {
        Request request = requests.get(from);
        return request != null && request.to().equals(to) && request.expiresAt() > clock.getAsLong();
    }

    /**
     * A asks B, or answers B's open request. Checked in order: yourself, either side already in a trade, the
     * pair's wait, the same-IP rule. An answer opens the session; otherwise the request is stored and B told.
     */
    public Outcome request(Player from, Player to) {
        UUID a = from.getUniqueId();
        UUID b = to.getUniqueId();
        if (a.equals(b)) {
            announcer.send(from, "trade-self");
            return Outcome.SELF;
        }
        if (sessions.containsKey(a)) {
            announcer.send(from, "trade-busy-self");
            return Outcome.BUSY_SELF;
        }
        if (sessions.containsKey(b)) {
            announcer.send(from, "trade-busy-other", name(to));
            return Outcome.BUSY_OTHER;
        }
        long wait = ledger.remaining(a, b, clock.getAsLong(), service.config().tradeCooldownMillis());
        if (wait > 0) {
            announcer.send(from, "trade-cooldown", name(to), Placeholder.unparsed("hours", String.valueOf((wait + 3_599_999L) / 3_600_000L)));
            return Outcome.COOLDOWN;
        }
        if (service.config().tradeBlockSameIp() && sameAddress(from, to)) {
            announcer.send(from, "trade-same-ip");
            return Outcome.SAME_IP;
        }
        if (hasRequest(b, a)) {
            open(from, to);
            return Outcome.OPENED;
        }
        if (hasRequest(a, b)) {
            announcer.send(from, "trade-request-pending", name(to));
            return Outcome.ALREADY_SENT;
        }
        requests.put(a, new Request(b, clock.getAsLong() + service.config().tradeRequestMillis()));
        announcer.send(from, "trade-request-sent", name(to),
                Placeholder.unparsed("seconds", String.valueOf(service.config().tradeRequestMillis() / 1000)));
        Component accept = service.config().messages().render("trade-accept-button")
                .clickEvent(ClickEvent.runCommand("/almanac trade " + from.getName()));
        announcer.send(to, "trade-request-received", name(from), Placeholder.component("accept", accept));
        return Outcome.SENT;
    }

    private boolean sameAddress(Player a, Player b) {
        String first = addressOf.apply(a);
        String second = addressOf.apply(b);
        return first != null && first.equals(second);
    }

    private void open(Player a, Player b) {
        // Each player trades with one person at a time, so their other outgoing requests are void.
        requests.remove(a.getUniqueId());
        requests.remove(b.getUniqueId());
        TradeSession session = new TradeSession(a.getUniqueId(), b.getUniqueId(), clock.getAsLong());
        sessions.put(a.getUniqueId(), session);
        sessions.put(b.getUniqueId(), session);
        for (Player player : List.of(a, b)) {
            Player partner = player == a ? b : a;
            session.setMenu(player.getUniqueId(), menus.render(session, player.getUniqueId()));
            announcer.send(player, "trade-opened", name(partner));
            player.openInventory(session.menu(player.getUniqueId()).getInventory());
        }
    }

    /** Puts up to {@code amount} more copies of the piece, never more than the player may give away. */
    public void offer(UUID player, String pieceId, int amount) {
        TradeSession session = sessions.get(player);
        if (session == null || amount <= 0) {
            return;
        }
        Map<String, Integer> offer = session.mutableOffer(player);
        int room = service.tradable(player, pieceId) - offer.getOrDefault(pieceId, 0);
        if (room <= 0 || !offer.containsKey(pieceId) && offer.size() >= MAX_OFFERED) {
            return;
        }
        offer.merge(pieceId, Math.min(room, amount), Integer::sum);
        changed(session);
    }

    public void retract(UUID player, String pieceId, int amount) {
        TradeSession session = sessions.get(player);
        if (session == null || amount <= 0 || !session.mutableOffer(player).containsKey(pieceId)) {
            return;
        }
        Map<String, Integer> offer = session.mutableOffer(player);
        int left = offer.get(pieceId) - amount;
        if (left > 0) {
            offer.put(pieceId, left);
        } else {
            offer.remove(pieceId);
        }
        changed(session);
    }

    public void turnPage(UUID player, int delta) {
        TradeSession session = sessions.get(player);
        if (session != null) {
            session.setPage(player, session.page(player) + delta);
            session.touch(clock.getAsLong());
            render(session, player);
        }
    }

    /** Confirming again takes the confirmation back. When both sides stand confirmed the swap runs. */
    public void confirm(UUID player) {
        TradeSession session = sessions.get(player);
        if (session == null) {
            return;
        }
        session.touch(clock.getAsLong());
        if (session.isConfirmed(player)) {
            session.clearConfirmations();
        } else if (session.offerOf(player).isEmpty() && session.offerOf(session.partnerOf(player)).isEmpty()) {
            Player online = Bukkit.getPlayer(player);
            if (online != null) {
                announcer.send(online, "trade-empty");
            }
            return;
        } else {
            session.confirm(player);
        }
        if (session.bothConfirmed()) {
            finish(session);
        } else {
            renderBoth(session);
        }
    }

    public void cancel(UUID player) {
        TradeSession session = sessions.get(player);
        if (session != null) {
            end(session, Ending.CANCELLED);
        }
    }

    /** A player left (or was kicked): their open request and any request aimed at them die, their trade is cancelled. */
    public void onQuit(UUID player) {
        requests.remove(player);
        requests.values().removeIf(request -> request.to().equals(player));
        cancel(player);
    }

    /** The viewer closed the trade window (Escape, or opened something else), which cancels the trade. */
    public void onClose(UUID player, org.bukkit.inventory.Inventory closed) {
        TradeSession session = sessions.get(player);
        if (session != null && session.menu(player) != null && session.menu(player).getInventory().equals(closed)) {
            end(session, Ending.CANCELLED);
        }
    }

    /** A player's pieces changed under an open trade (an admin command): trim their offer to what is left. */
    public void onCollectionChanged(UUID player) {
        TradeSession session = sessions.get(player);
        if (session == null || session.isEnded()) {
            return;
        }
        boolean trimmed = session.mutableOffer(player).entrySet().removeIf(offer -> {
            int allowed = service.tradable(player, offer.getKey());
            if (allowed <= 0) {
                return true;
            }
            offer.setValue(Math.min(offer.getValue(), allowed));
            return false;
        });
        if (trimmed) {
            changed(session);
        }
    }

    /** Ends every trade, used when the catalog or config changes under them and at shutdown. */
    public void cancelAll() {
        for (TradeSession session : new ArrayList<>(sessions.values())) {
            end(session, Ending.CANCELLED);
        }
        requests.clear();
    }

    /** Run about once a second: expires unanswered requests and idle trades. */
    public void tick() {
        long now = clock.getAsLong();
        for (Iterator<Map.Entry<UUID, Request>> it = requests.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            if (entry.getValue().expiresAt() > now) {
                continue;
            }
            it.remove();
            Player from = Bukkit.getPlayer(entry.getKey());
            Player to = Bukkit.getPlayer(entry.getValue().to());
            if (from != null && to != null) {
                announcer.send(from, "trade-request-expired", name(to));
            }
        }
        for (TradeSession session : new ArrayList<>(sessions.values())) {
            if (now - session.lastActivity() >= service.config().tradeIdleMillis()) {
                end(session, Ending.TIMED_OUT);
            }
        }
    }

    private void changed(TradeSession session) {
        session.clearConfirmations();
        session.touch(clock.getAsLong());
        renderBoth(session);
    }

    private void renderBoth(TradeSession session) {
        render(session, session.first());
        render(session, session.second());
    }

    private void render(TradeSession session, UUID player) {
        session.menu(player).adopt(menus.render(session, player));
    }

    private void finish(TradeSession session) {
        Player a = Bukkit.getPlayer(session.first());
        Player b = Bukkit.getPlayer(session.second());
        long now = clock.getAsLong();
        long cooldown = service.config().tradeCooldownMillis();
        if (a == null || b == null || ledger.remaining(session.first(), session.second(), now, cooldown) > 0) {
            end(session, Ending.FAILED);
            return;
        }
        // The session is retired before the swap runs, so the change listeners the swap fires can't touch it.
        retire(session);
        UUID first = session.first();
        UUID second = session.second();
        var firstGives = Map.copyOf(session.offerOf(first));
        var secondGives = Map.copyOf(session.offerOf(second));
        var swap = service.swap(first, firstGives, second, secondGives);
        if (!swap.ok()) {
            tell(session, Ending.FAILED);
            return;
        }
        ledger.record(first, second, now, cooldown);
        String hours = String.valueOf(cooldown / 3_600_000L);
        announcer.send(a, "trade-done", name(b), Placeholder.unparsed("gave", describe(firstGives)),
                Placeholder.unparsed("got", describe(secondGives)), Placeholder.unparsed("hours", hours));
        announcer.send(b, "trade-done", name(a), Placeholder.unparsed("gave", describe(secondGives)),
                Placeholder.unparsed("got", describe(firstGives)), Placeholder.unparsed("hours", hours));
        swap.completedForFirst().forEach(set -> announcer.setCompleted(a, set));
        swap.completedForSecond().forEach(set -> announcer.setCompleted(b, set));
        a.closeInventory();
        b.closeInventory();
    }

    private void retire(TradeSession session) {
        session.end();
        sessions.remove(session.first());
        sessions.remove(session.second());
    }

    private void end(TradeSession session, Ending ending) {
        if (session.isEnded()) {
            return;
        }
        retire(session);
        tell(session, ending);
    }

    private void tell(TradeSession session, Ending ending) {
        String key = switch (ending) {
            case CANCELLED -> "trade-cancelled";
            case TIMED_OUT -> "trade-timed-out";
            case FAILED -> "trade-failed";
        };
        for (UUID id : List.of(session.first(), session.second())) {
            Player player = Bukkit.getPlayer(id);
            Player partner = Bukkit.getPlayer(session.partnerOf(id));
            if (player == null) {
                continue;
            }
            if (partner != null) {
                announcer.send(player, key, name(partner));
            }
            player.closeInventory();
        }
    }

    private String describe(Map<String, Integer> pieces) {
        List<String> parts = new ArrayList<>();
        pieces.forEach((id, count) -> parts.add(service.catalog().piece(id).map(Piece::name).orElse(id) + (count > 1 ? " x" + count : "")));
        return parts.isEmpty() ? "nothing" : String.join(", ", parts);
    }

    private static net.kyori.adventure.text.minimessage.tag.resolver.TagResolver name(Player player) {
        return Placeholder.unparsed("player", player.getName());
    }
}
