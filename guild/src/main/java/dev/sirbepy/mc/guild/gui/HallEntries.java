package dev.sirbepy.mc.guild.gui;

import dev.sirbepy.mc.guild.Chat;
import dev.sirbepy.mc.guild.Guild;
import dev.sirbepy.mc.guild.data.GuildStore;
import dev.sirbepy.mc.guild.data.Member;
import dev.sirbepy.mc.guild.events.FirstDragon;
import dev.sirbepy.mc.guild.rank.Rank;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Who holds what in the Hall of Fame, as plain data. The mod screen's {@code "hall"} object
 * ({@link GuildSnapshots}) and the chest menu ({@link FameMenus}) both draw from these cards, so a record
 * can never show a different holder in one than in the other; the flat fallback rows read the store on
 * their own. Firsts never change hands; a record's holder is whoever leads its table today.
 */
final class HallEntries {

    static final String FIRSTS = "firsts", RECORDS = "records";

    enum Kind { FIRST, DRAGON, RECORD }

    /** HELD has holders; UNCLAIMED has none yet; EARLIER is a dragon that fell before the Guild kept records. */
    enum State { HELD, UNCLAIMED, EARLIER }

    record Holder(UUID id, String name) {
    }

    /**
     * {@code value} is the record's number with its unit ("212 contracts"), empty for a first; {@code when} the
     * date a first was earned; {@code table} a record's top places ("1. Alice: 212"). {@code color} is RGB.
     */
    record Card(String id, String section, Kind kind, String title, Material icon, int color, State state,
                List<Holder> holders, String value, String when, List<String> table) {
    }

    /** How many places a record's table lists. */
    static final int TABLE_PLACES = 5;

    private final Guild guild;

    HallEntries(Guild guild) {
        this.guild = guild;
    }

    /** Every card in display order: the firsts, then the records. */
    List<Card> cards() {
        GuildStore store = guild.store();
        List<Card> out = new ArrayList<>();
        for (Rank rank : Rank.values()) {
            if (rank == Rank.E) continue;
            out.add(first("first:" + rank.name(), "First " + rank.title(), Material.NAME_TAG, rank.color().value(),
                    store.firsts().get("first-rank-" + rank.name())));
        }
        out.add(first("firstContract", "The First Contract", Material.PAPER, Chat.BRONZE.value(),
                store.firsts().get("first-contract")));
        out.add(dragon(store));
        out.add(record("mostContracts", "Most contracts", Material.WRITABLE_BOOK, "contract", "contracts", Member::contractsDone));
        out.add(record("mostReputation", "Most reputation", Material.EXPERIENCE_BOTTLE, "reputation", "reputation", Member::reputation));
        out.add(record("longestStreak", "Longest daily streak", Material.CLOCK, "day", "days", m -> m.stat("best-streak")));
        out.add(record("mostBounties", "Most bounties", Material.CROSSBOW, "bounty", "bounties", m -> m.stat("bounties")));
        out.add(record("mostCommissions", "Most commissions", Material.BELL, "commission", "commissions", m -> m.stat("commissions-done")));
        out.add(record("mostExplored", "Most places explored", Material.COMPASS, "place", "places", m -> m.structuresSeen().size()));
        out.add(record("mostTitles", "Most titles", Material.NAME_TAG, "title", "titles", m -> m.titles().size()));
        return List.copyOf(out);
    }

    private Card first(String id, String title, Material icon, int color, GuildStore.First first) {
        if (first == null) {
            return new Card(id, FIRSTS, Kind.FIRST, title, icon, color, State.UNCLAIMED, List.of(), "", "", List.of());
        }
        return new Card(id, FIRSTS, Kind.FIRST, title, icon, color, State.HELD,
                List.of(new Holder(first.id(), first.name())), "", Text.dateTime(first.time(), guild.config().zone()), List.of());
    }

    private Card dragon(GuildStore store) {
        int color = NamedTextColor.LIGHT_PURPLE.value();
        if (!FirstDragon.done(store)) {
            return new Card("firstDragon", FIRSTS, Kind.DRAGON, "The First Dragon", Material.DRAGON_HEAD, color,
                    State.UNCLAIMED, List.of(), "", "", List.of());
        }
        if (FirstDragon.earlier(store)) {
            return new Card("firstDragon", FIRSTS, Kind.DRAGON, "The First Dragon", Material.DRAGON_HEAD, color,
                    State.EARLIER, List.of(), "", "", List.of());
        }
        List<Holder> party = new ArrayList<>();
        for (Map.Entry<UUID, String> e : FirstDragon.party(store).entrySet()) party.add(new Holder(e.getKey(), e.getValue()));
        return new Card("firstDragon", FIRSTS, Kind.DRAGON, "The First Dragon", Material.DRAGON_HEAD, color, State.HELD,
                List.copyOf(party), "", Text.dateTime(FirstDragon.time(store), guild.config().zone()), List.of());
    }

    private Card record(String id, String title, Material icon, String one, String many, ToIntFunction<Member> score) {
        List<Member> ranked = ranked(guild.store().members(), score);
        int color = Chat.BRONZE.value();
        if (ranked.isEmpty() || score.applyAsInt(ranked.getFirst()) <= 0) {
            return new Card(id, RECORDS, Kind.RECORD, title, icon, color, State.UNCLAIMED, List.of(), "", "", List.of());
        }
        Member leader = ranked.getFirst();
        int value = score.applyAsInt(leader);
        return new Card(id, RECORDS, Kind.RECORD, title, icon, color, State.HELD,
                List.of(new Holder(leader.id(), leader.name())),
                String.format(java.util.Locale.ROOT, "%,d", value) + " " + (value == 1 ? one : many), "", top(guild.store().members(), score));
    }

    /** Members by score, highest first; ties keep the store's order so the holder never flips between two sends. */
    private static List<Member> ranked(Collection<Member> members, ToIntFunction<Member> score) {
        List<Member> sorted = new ArrayList<>(members);
        sorted.sort(Comparator.comparingInt(score).reversed());
        return sorted;
    }

    /** "1. Alice: 212" for the top {@value #TABLE_PLACES} with a score above zero; empty when nobody has one. */
    static List<String> top(Collection<Member> members, ToIntFunction<Member> score) {
        List<String> lines = new ArrayList<>();
        int place = 1;
        for (Member m : ranked(members, score)) {
            int value = score.applyAsInt(m);
            if (value <= 0 || place > TABLE_PLACES) break;
            lines.add(place++ + ". " + m.name() + ": " + value);
        }
        return lines;
    }
}
