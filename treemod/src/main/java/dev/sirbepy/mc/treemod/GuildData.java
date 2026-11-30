package dev.sirbepy.mc.treemod;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One {@code guild:ui} snapshot from the server (GuildChannel in the Guild plugin): a screen name, a
 * title, header lines and a flat list of rows this mod renders as a {@link GuildScreen}. Every row's
 * label and tooltip lines are precomputed server-side, so this mod holds no Guild rules; a click only
 * echoes the row's id back as {@code {"op":"click",...}}.
 *
 * <p>The main screen may also carry a {@link Board} (a server that heard hello version
 * {@link TreeMod#GUILD_CLIENT_VERSION}): the same contracts and events as structured numbers, drawn by
 * {@link GuildBoardScreen}. Each board entry's {@code id} is a row id, so tooltips and clicks still come
 * from {@link #rows()}. A snapshot without a board, or a mod that predates it, uses the rows alone.
 */
public record GuildData(String screen, String title, List<String> subtitle, List<Row> rows, Board board, Hall hall) {

    static final int VERSION = 1;

    /** A snapshot with no hall: every screen but the Hall of Fame, and a server that predates it. */
    public GuildData(String screen, String title, List<String> subtitle, List<Row> rows, Board board) {
        this(screen, title, subtitle, rows, board, null);
    }

    /** The Hall of Fame as sections of cards ({@link HallScreen}); {@code rows} still carry the same cards flat. */
    public record Hall(List<Section> sections) {
    }

    public record Section(String id, String title, String note, List<Card> cards) {
    }

    /**
     * One first or record. {@code kind} is first, dragon or record; {@code state} is held, unclaimed or earlier
     * (a dragon that fell before the Guild kept records); {@code color} is the rank's RGB. {@code value} is a
     * record's number with its unit, {@code when} a first's date, {@code table} a record's top places.
     */
    public record Card(String id, String kind, String title, String icon, int color, String state, List<Holder> holders,
                       String value, String when, List<String> table) {
    }

    /** {@code id} is the player's uuid, which the screen turns into their skin face. */
    public record Holder(String id, String name) {
    }

    public record Row(String id, String label, boolean clickable, List<String> lines) {
    }

    /**
     * A daily, weekly or rare contract, the bounty or the featured commission. {@code state} is one of
     * progress, ready, done, locked; {@code kind} is daily, weekly, rare or empty.
     */
    public record Entry(String id, String kind, String title, String icon, String rank, int progress, int goal,
                        boolean visit, String state, int coins, int repReward, int levels, boolean bundle,
                        String endsIn, String claimedBy, List<String> objectives) {
        /** {@code objectives}: the plain tasks ("Breed Frogs twice"); empty from a server that predates them. */
        public Entry {
            objectives = objectives == null ? List.of() : List.copyOf(objectives);
        }

        public Entry(String id, String kind, String title, String icon, String rank, int progress, int goal,
                     boolean visit, String state, int coins, int repReward, int levels, boolean bundle,
                     String endsIn, String claimedBy) {
            this(id, kind, title, icon, rank, progress, goal, visit, state, coins, repReward, levels, bundle,
                    endsIn, claimedBy, List.of());
        }
    }

    /** The server-wide Grand Quest: {@code total} of {@code goal} together, {@code mine} of it yours. */
    public record Grand(String id, String title, String icon, int total, int goal, int mine, int threshold,
                        String state, int coins, int repReward, int levels, List<String> objectives) {
        public Grand {
            objectives = objectives == null ? List.of() : List.copyOf(objectives);
        }

        public Grand(String id, String title, String icon, int total, int goal, int mine, int threshold,
                     String state, int coins, int repReward, int levels) {
            this(id, title, icon, total, goal, mine, threshold, state, coins, repReward, levels, List.of());
        }
    }

    public record Activity(String id, String title, int score, String endsIn) {
    }

    /** The promotion card; {@code state} is max, active, ready, locked, cooldown or available. */
    public record Trial(String id, String label, String state, int progress, int goal, String endsIn,
                        List<String> objectives) {
        public Trial {
            objectives = objectives == null ? List.of() : List.copyOf(objectives);
        }

        public Trial(String id, String label, String state, int progress, int goal, String endsIn) {
            this(id, label, state, progress, goal, endsIn, List.of());
        }
    }

    public record Board(String rank, int rankColor, String name, String next, int rep, int repNext, int contracts,
                        int contractsNext, int coinsToday, int coinCap, int levelsToday, int levelCap, int rerolls,
                        int commissions, boolean office, String warp, List<Entry> dailies, Entry weekly,
                        Entry bounty, Grand grand, Activity activity, Entry featured, Trial trial) {
    }

    /** Null for anything that isn't a version-1 guild snapshot. */
    static GuildData parse(JsonObject o) {
        if (!"guild".equals(JsonParse.str(o, "type")) || JsonParse.num(o, "v") != VERSION) return null;
        List<Row> rows = new ArrayList<>();
        for (JsonElement e : JsonParse.arr(o, "rows")) {
            JsonObject r = e.getAsJsonObject();
            rows.add(new Row(JsonParse.str(r, "id"), JsonParse.str(r, "label"), JsonParse.bool(r, "clickable"),
                    JsonParse.strings(r, "lines")));
        }
        return new GuildData(JsonParse.str(o, "screen"), JsonParse.str(o, "title"), JsonParse.strings(o, "subtitle"),
                List.copyOf(rows), board(JsonParse.obj(o, "board")), hall(JsonParse.obj(o, "hall")));
    }

    private static Hall hall(JsonObject h) {
        if (h == null) return null;
        List<Section> sections = new ArrayList<>();
        for (JsonElement s : JsonParse.arr(h, "sections")) {
            if (!s.isJsonObject()) continue;
            JsonObject so = s.getAsJsonObject();
            List<Card> cards = new ArrayList<>();
            for (JsonElement c : JsonParse.arr(so, "cards")) {
                if (c.isJsonObject()) cards.add(card(c.getAsJsonObject()));
            }
            sections.add(new Section(orEmpty(JsonParse.str(so, "id")), orEmpty(JsonParse.str(so, "title")),
                    orEmpty(JsonParse.str(so, "note")), List.copyOf(cards)));
        }
        return new Hall(List.copyOf(sections));
    }

    private static Card card(JsonObject o) {
        List<Holder> holders = new ArrayList<>();
        for (JsonElement e : JsonParse.arr(o, "holders")) {
            if (!e.isJsonObject()) continue;
            JsonObject h = e.getAsJsonObject();
            holders.add(new Holder(orEmpty(JsonParse.str(h, "id")), orEmpty(JsonParse.str(h, "name"))));
        }
        // A missing state reads as unclaimed, the dim look, so a half-sent card never claims a holder it lacks.
        String state = JsonParse.str(o, "state");
        return new Card(orEmpty(JsonParse.str(o, "id")), orEmpty(JsonParse.str(o, "kind")), orEmpty(JsonParse.str(o, "title")),
                JsonParse.str(o, "icon"), JsonParse.num(o, "color") | 0xFF000000, state == null || state.isEmpty() ? "unclaimed" : state,
                List.copyOf(holders), orEmpty(JsonParse.str(o, "value")), orEmpty(JsonParse.str(o, "when")),
                JsonParse.strings(o, "table"));
    }

    private static Board board(JsonObject b) {
        if (b == null) return null;
        List<Entry> dailies = new ArrayList<>();
        for (JsonElement e : JsonParse.arr(b, "dailies")) {
            if (e.isJsonObject()) dailies.add(entry(e.getAsJsonObject()));
        }
        return new Board(orEmpty(JsonParse.str(b, "rank")), JsonParse.num(b, "rankColor") | 0xFF000000,
                orEmpty(JsonParse.str(b, "name")), orEmpty(JsonParse.str(b, "next")), JsonParse.num(b, "rep"),
                JsonParse.num(b, "repNext"), JsonParse.num(b, "contracts"), JsonParse.num(b, "contractsNext"),
                JsonParse.num(b, "coinsToday"), JsonParse.num(b, "coinCap"), JsonParse.num(b, "levelsToday"),
                JsonParse.num(b, "levelCap"), JsonParse.num(b, "rerolls"), JsonParse.num(b, "commissions"),
                JsonParse.bool(b, "office"), orEmpty(JsonParse.str(b, "warp")), List.copyOf(dailies),
                entry(JsonParse.obj(b, "weekly")), entry(JsonParse.obj(b, "bounty")), grand(JsonParse.obj(b, "grand")),
                activity(JsonParse.obj(b, "activity")), entry(JsonParse.obj(b, "featured")), trial(JsonParse.obj(b, "trial")));
    }

    private static Entry entry(JsonObject o) {
        if (o == null) return null;
        return new Entry(orEmpty(JsonParse.str(o, "id")), orEmpty(JsonParse.str(o, "kind")), orEmpty(JsonParse.str(o, "title")),
                JsonParse.str(o, "icon"), orEmpty(JsonParse.str(o, "rank")), JsonParse.num(o, "progress"),
                JsonParse.num(o, "goal"), JsonParse.bool(o, "visit"), state(o), JsonParse.num(o, "coins"),
                JsonParse.num(o, "repReward"), JsonParse.num(o, "levels"), JsonParse.bool(o, "bundle"),
                orEmpty(JsonParse.str(o, "endsIn")), orEmpty(JsonParse.str(o, "claimedBy")), JsonParse.strings(o, "objectives"));
    }

    private static Grand grand(JsonObject o) {
        if (o == null) return null;
        return new Grand(orEmpty(JsonParse.str(o, "id")), orEmpty(JsonParse.str(o, "title")), JsonParse.str(o, "icon"),
                JsonParse.num(o, "total"), JsonParse.num(o, "goal"), JsonParse.num(o, "mine"),
                JsonParse.num(o, "threshold"), state(o), JsonParse.num(o, "coins"), JsonParse.num(o, "repReward"),
                JsonParse.num(o, "levels"), JsonParse.strings(o, "objectives"));
    }

    private static Activity activity(JsonObject o) {
        if (o == null) return null;
        return new Activity(orEmpty(JsonParse.str(o, "id")), orEmpty(JsonParse.str(o, "title")),
                JsonParse.num(o, "score"), orEmpty(JsonParse.str(o, "endsIn")));
    }

    private static Trial trial(JsonObject o) {
        if (o == null) return null;
        return new Trial(orEmpty(JsonParse.str(o, "id")), orEmpty(JsonParse.str(o, "label")), orEmpty(JsonParse.str(o, "state")),
                JsonParse.num(o, "progress"), JsonParse.num(o, "goal"), orEmpty(JsonParse.str(o, "endsIn")),
                JsonParse.strings(o, "objectives"));
    }

    /** A missing state reads as progress, the neutral look, so a half-sent entry never claims to be claimable. */
    private static String state(JsonObject o) {
        String s = JsonParse.str(o, "state");
        return s == null || s.isEmpty() ? "progress" : s;
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
