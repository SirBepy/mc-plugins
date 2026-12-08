package dev.sirbepy.mc.guild.gui;

import dev.sirbepy.mc.core.gui.SidebarSlot;
import dev.sirbepy.mc.guild.Chat;
import dev.sirbepy.mc.guild.Guild;
import dev.sirbepy.mc.guild.contract.ContractDef;
import dev.sirbepy.mc.guild.contract.Objective;
import dev.sirbepy.mc.guild.data.ActiveContract;
import dev.sirbepy.mc.guild.data.Commission;
import dev.sirbepy.mc.guild.data.Member;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The contracts sidebar ({@code /guild brief}): every open contract with each part's own count. Redrawn
 * once a second, since gather parts follow the inventory. Like Haru's Spirit Requests sidebar and Tag's
 * board it never takes the slot from a scoreboard it didn't hand out; it waits and appears once free.
 */
public final class QuestBrief implements Listener {

    /** One sidebar line; {@code done} marks a met requirement. */
    record Line(String text, boolean done) {
    }

    /** The client shows no more than this many sidebar lines. */
    static final int MAX_LINES = 15;

    /** Haru draws its sidebar a second after join; waiting longer lets it keep the slot it had. */
    private static final long JOIN_GRACE_MILLIS = 2_000L;

    private static final String OBJECTIVE = "guild-brief";
    private static final Logger LOG = Logger.getLogger("guild.brief");

    private final Guild guild;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, List<Line>> drawn = new HashMap<>();
    private final Map<UUID, Long> joined = new HashMap<>();
    private Consumer<Scoreboard> created = board -> {
    };
    private Consumer<Scoreboard> dropped = board -> {
    };

    QuestBrief(Guild guild) {
        this.guild = guild;
    }

    /** Hooks for every scoreboard handed out and given up (Names mirrors its hidden nametags onto them). */
    public void onScoreboards(Consumer<Scoreboard> created, Consumer<Scoreboard> dropped) {
        this.created = created;
        this.dropped = dropped;
    }

    public void toggle(Player player) {
        Member member = guild.member(player);
        if (member == null) {
            Chat.send(player, "You aren't a member yet. Register with Lyra at the Guild Hall: /warp guild");
            return;
        }
        member.setQuestBrief(!member.questBrief());
        guild.store().save();
        joined.remove(player.getUniqueId());
        if (!member.questBrief()) {
            Chat.send(player, "Guild contracts sidebar is now off.");
        } else if (SidebarSlot.freeToUse(player, OBJECTIVE)) {
            Chat.send(player, "Guild contracts sidebar is now on.");
        } else {
            Chat.send(player, "Guild contracts sidebar is on, but another sidebar (Spirit Requests or /tag board) "
                    + "has the spot. It appears once that one is off.", NamedTextColor.YELLOW);
        }
        refresh(player);
    }

    public void tick(Collection<? extends Player> online) {
        for (Player player : online) {
            Long since = joined.get(player.getUniqueId());
            if (since == null || guild.clock().nowMillis() - since >= JOIN_GRACE_MILLIS) {
                refresh(player);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        joined.put(event.getPlayer().getUniqueId(), guild.clock().nowMillis());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        joined.remove(event.getPlayer().getUniqueId());
        drop(event.getPlayer().getUniqueId());
    }

    private void refresh(Player player) {
        Member stored = guild.store().member(player.getUniqueId());
        if (stored == null || !stored.questBrief()) {
            hide(player);
            return;
        }
        if (!SidebarSlot.freeToUse(player, OBJECTIVE)) {
            return;
        }
        try {
            show(player, lines(player, guild.member(player)));
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not draw the contracts sidebar for " + player.getName(), e);
        }
    }

    private void show(Player player, List<Line> lines) {
        UUID id = player.getUniqueId();
        Scoreboard board = boards.get(id);
        if (board == null) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            board.registerNewObjective(OBJECTIVE, Criteria.DUMMY, Component.text("Guild Contracts", Chat.BRONZE))
                    .setDisplaySlot(DisplaySlot.SIDEBAR);
            boards.put(id, board);
            created.accept(board);
        }
        if (!lines.equals(drawn.get(id))) {
            render(board, lines);
            drawn.put(id, lines);
        }
        if (player.getScoreboard() != board) {
            player.setScoreboard(board);
        }
    }

    private void render(Scoreboard board, List<Line> lines) {
        var objective = board.getObjective(OBJECTIVE);
        for (String entry : List.copyOf(board.getEntries())) {
            board.resetScores(entry);
        }
        int score = lines.size();
        for (Line line : lines) {
            Score row = objective.getScore("line-" + score);
            row.setScore(score--);
            row.customName(Component.text(line.text(), line.done() ? NamedTextColor.GREEN : NamedTextColor.WHITE));
            row.numberFormat(NumberFormat.blank());
        }
    }

    /** Back to the main scoreboard, only if the player is still looking at the board we gave them. */
    private void hide(Player player) {
        Scoreboard mine = boards.get(player.getUniqueId());
        if (mine != null && player.getScoreboard() == mine) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        drop(player.getUniqueId());
    }

    private void drop(UUID player) {
        drawn.remove(player);
        Scoreboard board = boards.remove(player);
        if (board != null) {
            dropped.accept(board);
        }
    }

    /**
     * Trial, weekly, dailies, then commissions the member has started. A contract with several parts gets
     * its title above them; the titles go first when the sidebar runs out of room.
     */
    List<Line> lines(Player player, Member member) {
        List<Line> titled = new ArrayList<>();
        List<Line> parts = new ArrayList<>();
        List<ActiveContract> contracts = new ArrayList<>();
        contracts.add(member.trial());
        contracts.add(member.weekly());
        contracts.addAll(member.dailies());
        for (ActiveContract active : contracts) {
            if (active == null || active.claimed() || active.def() == null) {
                continue;
            }
            ContractDef def = active.def();
            if (def.objectives().size() > 1) {
                titled.add(new Line(def.title(), false));
            }
            for (int i = 0; i < def.objectives().size(); i++) {
                Line line = line(def.objectives().get(i), GuildMenus.partValue(player, active, i));
                titled.add(line);
                parts.add(line);
            }
        }
        for (Commission commission : guild.store().commissions()) {
            if (!commission.open() || !guild.office().eligibleFor(member, commission)) {
                continue;
            }
            Objective o = commission.objective();
            int value = o.kind() == Objective.Kind.GATHER ? Guild.carried(player, o) : commission.progress(member.id());
            if (value > 0) {
                titled.add(line(o, value));
                parts.add(line(o, value));
            }
        }
        if (parts.isEmpty()) {
            return List.of(new Line("No open contracts", false));
        }
        if (titled.size() <= MAX_LINES) {
            return titled;
        }
        if (parts.size() <= MAX_LINES) {
            return parts;
        }
        List<Line> cut = new ArrayList<>(parts.subList(0, MAX_LINES - 1));
        cut.add(new Line("+" + (parts.size() - cut.size()) + " more in /guild", false));
        return cut;
    }

    private static Line line(Objective o, int value) {
        return new Line(o.text() + ": " + value + " / " + o.amount(), value >= o.amount());
    }
}
