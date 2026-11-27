package dev.sirbepy.mc.guild.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.sirbepy.mc.guild.Guild;
import dev.sirbepy.mc.guild.config.GuildConfig;
import dev.sirbepy.mc.guild.contract.ContractDef;
import dev.sirbepy.mc.guild.contract.Objective;
import dev.sirbepy.mc.guild.contract.Reward;
import dev.sirbepy.mc.guild.contract.Trials;
import dev.sirbepy.mc.guild.data.ActiveContract;
import dev.sirbepy.mc.guild.data.Commission;
import dev.sirbepy.mc.guild.data.Member;
import dev.sirbepy.mc.guild.events.EventPools;
import dev.sirbepy.mc.guild.events.ServerEvents;
import dev.sirbepy.mc.guild.rank.Rank;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The structured "board" object of the main-screen {@code guild:ui} snapshot, for clients that said
 * hello with version {@link #CLIENT_VERSION} or newer (the mod's wide-board screen). Numbers, states and
 * item ids only; no display text beyond titles and time-left strings, so the mod draws bars, badges and
 * colours itself. Every entry's {@code id} is the id of a flat row in the same snapshot, which keeps the
 * tooltip lines and the click request shared with the older screen and with {@link GuildChannel}'s click
 * handling. A client that never sends version 2 gets no board and keeps the flat rows.
 */
final class GuildBoard {

    /** The {@code guild:ui} hello version that understands {@code "board"}. */
    static final int CLIENT_VERSION = 2;

    /** Contract and event states: the mod picks the colour and the badge from these. */
    static final String PROGRESS = "progress", READY = "ready", DONE = "done", LOCKED = "locked";

    private final Guild guild;
    private final GuildSnapshotText text;

    GuildBoard(Guild guild, GuildSnapshotText text) {
        this.guild = guild;
        this.text = text;
    }

    JsonObject build(Player player, Member member) {
        GuildConfig cfg = guild.config();
        Rank rank = member.rank();
        Rank next = rank.next();
        JsonObject b = new JsonObject();
        b.addProperty("rank", rank.name());
        b.addProperty("rankColor", rank.color().value());
        b.addProperty("name", player.getName());
        b.addProperty("next", next == null ? "" : next.name());
        b.addProperty("rep", member.reputation());
        b.addProperty("repNext", next == null ? 0 : next.reputation());
        b.addProperty("contracts", member.contractsDone());
        b.addProperty("contractsNext", next == null ? 0 : next.contracts());
        b.addProperty("coinsToday", member.coinsToday());
        b.addProperty("coinCap", cfg.dailyCoinCap());
        b.addProperty("levelsToday", member.levelsToday());
        b.addProperty("levelCap", cfg.dailyLevelCap());
        b.addProperty("rerolls", Math.max(0, rank.rerolls() - member.rerollsUsed()));
        b.addProperty("commissions", guild.store().commissions().stream().filter(Commission::open).count());
        b.addProperty("office", guild.isGuildmaster(player));
        b.addProperty("warp", HallDesk.WARP);

        JsonArray dailies = new JsonArray();
        for (int i = 0; i < member.dailies().size(); i++) {
            JsonObject daily = contract("daily" + i, member.dailies().get(i), player);
            if (daily != null) dailies.add(daily);
        }
        b.add("dailies", dailies);
        ActiveContract weekly = member.weekly();
        JsonObject weeklyJson = weekly == null ? null : contract("weekly", weekly, player);
        if (weeklyJson != null) b.add("weekly", weeklyJson);

        JsonObject bounty = bounty(member);
        if (bounty != null) b.add("bounty", bounty);
        JsonObject grand = grand(member);
        if (grand != null) b.add("grand", grand);
        ServerEvents.ActivityKind activity = guild.events().activity();
        if (activity != null) {
            JsonObject a = new JsonObject();
            a.addProperty("id", "activity");
            a.addProperty("title", activity.title());
            a.addProperty("score", guild.events().score(member));
            a.addProperty("endsIn", Text.duration(guild.events().activityEnds() - guild.clock().nowMillis()));
            b.add("activity", a);
        }
        JsonObject featured = featured(player, member);
        if (featured != null) b.add("featured", featured);
        b.add("trial", trial(player, member));
        return b;
    }

    /** One daily, weekly or rare contract; null when its definition no longer exists (the flat row says "Unavailable"). */
    private JsonObject contract(String id, ActiveContract active, Player player) {
        ContractDef def = active.def();
        if (def == null) return null;
        int value = 0, goal = 0;
        boolean ready = true;
        for (int i = 0; i < def.objectives().size(); i++) {
            Objective o = def.objectives().get(i);
            int have = o.kind() == Objective.Kind.GATHER ? Guild.carried(player, o) : active.progress(i);
            value += Math.min(have, o.amount());
            goal += o.amount();
            ready &= have >= o.amount();
        }
        Reward reward = active.reward();
        JsonObject c = new JsonObject();
        c.addProperty("id", id);
        c.addProperty("kind", def.type() == ContractDef.Type.RARE ? "rare" : def.type() == ContractDef.Type.WEEKLY ? "weekly" : "daily");
        c.addProperty("title", def.title());
        c.addProperty("icon", item(active.claimed() ? Material.PAPER : def.icon()));
        c.addProperty("rank", def.rank().name());
        c.addProperty("progress", value);
        c.addProperty("goal", goal);
        c.addProperty("visit", def.objectives().size() == 1 && def.objectives().getFirst().isVisit());
        c.addProperty("state", active.claimed() ? DONE : ready ? READY : PROGRESS);
        reward(c, reward.coins(), reward.reputation(), reward.levels());
        c.addProperty("bundle", reward.bundle());
        return c;
    }

    private JsonObject bounty(Member member) {
        ServerEvents events = guild.events();
        EventPools.Bounty bounty = events.bounty();
        if (bounty == null) return null;
        boolean eligible = events.bountyEligible(member);
        int goal = bounty.objective().amount();
        int progress = eligible ? Math.min(events.bountyProgress(member), goal) : 0;
        JsonObject o = new JsonObject();
        o.addProperty("id", "bounty");
        o.addProperty("title", bounty.title());
        o.addProperty("icon", item(bounty.icon()));
        o.addProperty("rank", bounty.minRank().name());
        o.addProperty("progress", progress);
        o.addProperty("goal", goal);
        o.addProperty("state", events.bountyClaimed() ? DONE : !eligible ? LOCKED : progress >= goal ? READY : PROGRESS);
        o.addProperty("claimedBy", events.bountyClaimed() ? events.bountyClaimedBy() : "");
        o.addProperty("endsIn", events.bountyClaimed() ? "" : Text.duration(events.bountyEnds() - guild.clock().nowMillis()));
        reward(o, bounty.coins(), bounty.reputation(), 2);
        return o;
    }

    private JsonObject grand(Member member) {
        ServerEvents events = guild.events();
        EventPools.GrandQuest quest = events.grandQuest();
        if (quest == null) return null;
        int mine = events.contribution(member);
        boolean claimed = events.grandClaimed(member);
        boolean claimable = events.grandDone() && mine >= events.threshold() && !claimed;
        JsonObject o = new JsonObject();
        o.addProperty("id", "grand");
        o.addProperty("title", quest.title());
        o.addProperty("icon", item(quest.icon()));
        o.addProperty("total", Math.min(events.grandTotal(), quest.goal()));
        o.addProperty("goal", quest.goal());
        o.addProperty("mine", mine);
        o.addProperty("threshold", events.threshold());
        o.addProperty("state", claimed ? DONE : claimable ? READY : PROGRESS);
        reward(o, ServerEvents.GRAND_COINS, ServerEvents.GRAND_REPUTATION, ServerEvents.GRAND_LEVELS);
        return o;
    }

    private JsonObject featured(Player player, Member member) {
        Commission featured = guild.office().featured();
        if (featured == null) return null;
        Objective o = featured.objective();
        boolean eligible = guild.office().eligibleFor(member, featured);
        int value = !eligible ? 0
                : o.kind() == Objective.Kind.GATHER ? Guild.carried(player, o) : featured.progress(member.id());
        JsonObject f = new JsonObject();
        f.addProperty("id", "featured");
        f.addProperty("title", o.text());
        f.addProperty("progress", Math.min(value, o.amount()));
        f.addProperty("goal", o.amount());
        f.addProperty("state", !eligible ? LOCKED : value >= o.amount() ? READY : PROGRESS);
        reward(f, featured.reward(), Guild.COMMISSION_REPUTATION, 0);
        return f;
    }

    /**
     * The promotion card. {@code state}: {@code max} (S-Rank), {@code active} / {@code ready} (a trial is
     * running, and whether every part is met), {@code locked} (reputation or contracts short),
     * {@code cooldown} (the examiner will see you later) or {@code available} (click to begin).
     */
    private JsonObject trial(Player player, Member member) {
        Rank next = member.rank().next();
        JsonObject t = new JsonObject();
        t.addProperty("id", "trial");
        t.addProperty("label", text.trialLabel(member));
        if (next == null) {
            t.addProperty("state", "max");
            return t;
        }
        ActiveContract trial = member.trial();
        if (trial != null && !trial.claimed() && trial.def() != null) {
            int value = 0, goal = 0;
            boolean ready = true;
            for (int i = 0; i < trial.def().objectives().size(); i++) {
                Objective o = trial.def().objectives().get(i);
                int have = o.kind() == Objective.Kind.GATHER ? Guild.carried(player, o) : trial.progress(i);
                value += Math.min(have, o.amount());
                goal += o.amount();
                ready &= have >= o.amount();
            }
            t.addProperty("state", ready ? "ready" : "active");
            t.addProperty("progress", value);
            t.addProperty("goal", goal);
            long left = member.trialStarted() + Trials.days(next) * Guild.DAY - guild.clock().nowMillis();
            t.addProperty("endsIn", Text.duration(left));
            return t;
        }
        boolean qualifies = Guild.qualifies(member);
        boolean waiting = member.trialRetryAfter() > guild.clock().nowMillis();
        t.addProperty("state", !qualifies ? "locked" : waiting ? "cooldown" : "available");
        return t;
    }

    private static void reward(JsonObject o, int coins, int reputation, int levels) {
        o.addProperty("coins", coins);
        o.addProperty("repReward", reputation);
        o.addProperty("levels", levels);
    }

    /** {@code minecraft:fishing_rod}, the id the mod looks up in its item registry. */
    private static String item(Material material) {
        return material.getKey().toString();
    }
}
