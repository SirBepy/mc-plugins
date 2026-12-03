package dev.sirbepy.mc.treemod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * What a clicked card on the wide board opens into: the quest's full text first (wrapped, never clipped),
 * then only the essentials (progress, reward, what to do next) and, when the click would do something on the
 * server, one action button. Free of Minecraft types like {@link BoardLayout}, which gives the expanded card
 * its extra height; {@link GuildBoardScreen} only draws the lines. Every number and title comes from the
 * snapshot's board object; only the per-part counts of trials and multi-part contracts are read from the flat
 * row's lines, since the board object does not carry them.
 */
final class BoardDetail {

    static final int LINE_H = 10, PAD_TOP = 5, PAD_BOTTOM = 5, TEXT_PAD = 7, ACTION_H = 14, ACTION_GAP = 3;

    /** How the screen colours a line: the quest text, plain facts, secondary hints, good news. */
    enum Tone { TITLE, TASK, BODY, DIM, GOOD }

    record Line(String text, Tone tone) {
    }

    /** {@code action} is the button label, empty when the card has nothing to send. */
    record Detail(List<Line> lines, String action) {
        boolean hasAction() {
            return !action.isEmpty();
        }

        /** Pixels the card grows by when open. */
        int height() {
            return PAD_TOP + lines.size() * LINE_H + (hasAction() ? ACTION_GAP + ACTION_H : 0) + PAD_BOTTOM;
        }
    }

    /** A hit box in the board's local coordinates. */
    record Rect(int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private BoardDetail() {
    }

    /** The action button's box inside an expanded card: along its bottom edge, inside the text margins. */
    static Rect actionRect(BoardLayout.Cell c) {
        return new Rect(c.x() + TEXT_PAD, c.y() + c.h() - PAD_BOTTOM - ACTION_H, c.w() - 2 * TEXT_PAD, ACTION_H);
    }

    /** The width the card's text may use. */
    static int textWidth(int cardWidth) {
        return cardWidth - 2 * TEXT_PAD;
    }

    // ---- the cards ----

    /** A daily, weekly, bounty or featured commission without its flat row's lines. */
    static Detail contract(BoardLayout.Kind kind, GuildData.Entry e, GuildData.Board b, int textW, ToIntFunction<String> width) {
        return contract(kind, e, b, List.of(), textW, width);
    }

    /**
     * A daily, weekly, bounty or featured commission; {@code kind} says which. {@code rowLines} are the flat
     * row's tooltip lines, where the server lists each part of a multi-part contract with its own count.
     */
    static Detail contract(BoardLayout.Kind kind, GuildData.Entry e, GuildData.Board b, List<String> rowLines, int textW,
                           ToIntFunction<String> width) {
        List<Line> out = new ArrayList<>();
        BoardLayout.Parts count = BoardLayout.parts(rowLines);
        // A claimed card lists only the tasks: a server may still count its handed-in items as missing.
        boolean listed = count.multi() && !"done".equals(e.state());
        if (listed) {
            wrap(out, "Do all of these:", Tone.TASK, textW, width);
            parts(out, rowLines, textW, width);
        } else if (!tasks(out, e.objectives(), textW, width)) {
            title(out, e.title(), textW, width);
        }
        String state = e.state();
        String action = "";
        if ("locked".equals(state)) {
            wrap(out, kind == BoardLayout.Kind.BOUNTY ? "Open to " + e.rank() + "-Rank and up." : "Not open to you.", Tone.DIM, textW, width);
        } else if ("done".equals(state)) {
            wrap(out, kind == BoardLayout.Kind.BOUNTY ? "Claimed by " + e.claimedBy() + "." : "Completed. The Guild thanks you.", Tone.DIM, textW, width);
        } else {
            wrap(out, listed ? "Parts done: " + count.done() + " of " + count.total()
                    : (e.visit() ? "Status: " : "Progress: ") + BoardLayout.progressText(e), Tone.BODY, textW, width);
            rewardLines(out, e.coins(), e.repReward(), e.levels(), e.bundle(), textW, width);
            if ("ready".equals(state)) {
                // The button says it all; the hand-in hint only shows when there is nothing to press.
                action = "Claim reward";
            } else if (kind == BoardLayout.Kind.BOUNTY) {
                wrap(out, "First to finish and claim it wins." + (e.endsIn().isEmpty() ? "" : " Ends in " + e.endsIn() + "."),
                        Tone.DIM, textW, width);
            } else if (kind == BoardLayout.Kind.FEATURED) {
                wrap(out, "Claim it here when you are done.", Tone.DIM, textW, width);
            } else {
                wrap(out, "Then hand it in at the Guild Hall: " + b.warp(), Tone.DIM, textW, width);
                if (kind == BoardLayout.Kind.DAILY && b.rerolls() > 0) {
                    wrap(out, "Right-click at the desk for a different one (" + b.rerolls() + " rerolls left).", Tone.DIM, textW, width);
                }
            }
        }
        return new Detail(List.copyOf(out), action);
    }

    static Detail grand(GuildData.Grand q, int textW, ToIntFunction<String> width) {
        List<Line> out = new ArrayList<>();
        if (!tasks(out, q.objectives(), textW, width)) title(out, q.title(), textW, width);
        wrap(out, "Together: " + BoardLayout.number(q.total()) + " / " + BoardLayout.number(q.goal()), Tone.BODY, textW, width);
        wrap(out, "Yours: " + BoardLayout.number(q.mine()) + " (" + BoardLayout.number(q.threshold()) + " earns a share)",
                q.mine() >= q.threshold() ? Tone.GOOD : Tone.BODY, textW, width);
        wrap(out, "Share: " + rewardLine(q.coins(), q.repReward(), q.levels(), false).substring("Reward: ".length()), Tone.BODY, textW, width);
        String action = "";
        if ("done".equals(q.state())) {
            wrap(out, "Your share is claimed.", Tone.DIM, textW, width);
        } else if ("ready".equals(q.state())) {
            action = "Claim share";
        } else {
            wrap(out, "Everyone adds to it; reach " + BoardLayout.number(q.threshold()) + " yourself to earn a share.", Tone.DIM, textW, width);
        }
        return new Detail(List.copyOf(out), action);
    }

    /**
     * The promotion card. {@code rowLines} are the flat row's tooltip lines, where the server lists a trial's
     * parts ("- Defeat 10 Skeletons: 3 / 10") and the time left; they are picked by shape, never shown whole.
     */
    static Detail trial(GuildData.Trial t, GuildData.Board b, List<String> rowLines, int textW, ToIntFunction<String> width) {
        List<Line> out = new ArrayList<>();
        String action = "";
        switch (t.state()) {
            case "max" -> {
                title(out, t.label(), textW, width);
                wrap(out, "You stand at the summit of the Guild.", Tone.DIM, textW, width);
            }
            case "locked" -> {
                wrap(out, b.next().isEmpty() ? "Needed for a promotion trial:" : "Needed for the " + b.next() + "-Rank trial:",
                        Tone.TASK, textW, width);
                wrap(out, "Reputation: " + BoardLayout.number(b.rep()) + " / " + BoardLayout.number(b.repNext()) + toGo(b.repNext() - b.rep()),
                        b.rep() >= b.repNext() ? Tone.GOOD : Tone.BODY, textW, width);
                wrap(out, "Contracts: " + b.contracts() + " / " + b.contractsNext() + toGo(b.contractsNext() - b.contracts()),
                        b.contracts() >= b.contractsNext() ? Tone.GOOD : Tone.BODY, textW, width);
                wrap(out, "Then the examiner sets you a Promotion Trial.", Tone.DIM, textW, width);
            }
            case "cooldown" -> {
                title(out, t.label(), textW, width);
                wrap(out, "The examiner will see you again later.", Tone.DIM, textW, width);
            }
            case "available" -> {
                trialParts(out, t, rowLines, "Do all of these to pass:", textW, width);
                pick(out, rowLines, "You get ", Tone.BODY, textW, width);
                action = "Begin trial";
            }
            default -> {
                trialParts(out, t, rowLines, "Do all of these in time:", textW, width);
                pick(out, rowLines, "Dying wipes", Tone.DIM, textW, width);
                wrap(out, "Progress: " + t.progress() + "/" + t.goal(), Tone.BODY, textW, width);
                pick(out, rowLines, "Time left", Tone.BODY, textW, width);
                pick(out, rowLines, "Reward", Tone.BODY, textW, width);
                if ("ready".equals(t.state())) {
                    action = "Complete trial";
                } else {
                    wrap(out, "Finish every part, then come back.", Tone.DIM, textW, width);
                }
            }
        }
        return new Detail(List.copyOf(out), action);
    }

    // ---- helpers ----

    private static void title(List<Line> out, String text, int textW, ToIntFunction<String> width) {
        wrap(out, text, Tone.TITLE, textW, width);
    }

    /**
     * What the quest asks, in the server's own plain words, before anything else; false (nothing added) from a
     * server that predates the field, so the caller falls back to the title.
     */
    private static boolean tasks(List<Line> out, List<String> objectives, int textW, ToIntFunction<String> width) {
        if (objectives.isEmpty()) return false;
        if (objectives.size() == 1) {
            wrap(out, "Task: " + objectives.getFirst(), Tone.TASK, textW, width);
        } else {
            wrap(out, "Do all of these:", Tone.TASK, textW, width);
            for (String o : objectives) wrap(out, "- " + o, Tone.TASK, textW, width);
        }
        return true;
    }

    private static String toGo(int missing) {
        return missing > 0 ? " (" + BoardLayout.number(missing) + " to go)" : " (done)";
    }

    /**
     * The trial's parts under a heading; the flat row's lines are preferred (they carry each part's progress),
     * the board's own objectives are used when the row has none, and the card's title when neither exists.
     */
    private static void trialParts(List<Line> out, GuildData.Trial t, List<String> rowLines, String heading, int textW, ToIntFunction<String> width) {
        List<Line> parts = new ArrayList<>();
        parts(parts, rowLines, textW, width);
        if (parts.isEmpty()) {
            for (String o : t.objectives()) wrap(parts, "- " + o, Tone.BODY, textW, width);
        }
        if (parts.isEmpty()) {
            title(out, t.label(), textW, width);
            return;
        }
        wrap(out, heading, Tone.TASK, textW, width);
        out.addAll(parts);
    }

    /** A flat row's "- part" lines, each wrapped, a leading "!" (the server's done marker) turning one green. */
    private static void parts(List<Line> out, List<String> rowLines, int textW, ToIntFunction<String> width) {
        for (String raw : rowLines) {
            boolean done = raw.startsWith("!");
            String line = done ? raw.substring(1) : raw;
            if (line.startsWith("- ")) wrap(out, line, done ? Tone.GOOD : Tone.BODY, textW, width);
        }
    }

    /** The first row line starting with {@code prefix}, if any, with the server's "!" marker dropped. */
    private static void pick(List<Line> out, List<String> rowLines, String prefix, Tone tone, int textW, ToIntFunction<String> width) {
        for (String raw : rowLines) {
            String line = raw.startsWith("!") ? raw.substring(1) : raw;
            if (line.startsWith(prefix)) {
                wrap(out, line, tone, textW, width);
                return;
            }
        }
    }

    /** "Reward: 35 coins, +14 reputation, +1 level, a supply bundle", only the parts that exist. */
    static String rewardLine(int coins, int rep, int levels, boolean bundle) {
        List<String> parts = rewardParts(coins, rep, levels, bundle);
        return "Reward: " + (parts.isEmpty() ? "none" : String.join(", ", parts));
    }

    private static List<String> rewardParts(int coins, int rep, int levels, boolean bundle) {
        List<String> parts = new ArrayList<>();
        if (coins > 0) parts.add(BoardLayout.number(coins) + (coins == 1 ? " coin" : " coins"));
        if (rep > 0) parts.add("+" + rep + " reputation");
        if (levels > 0) parts.add("+" + levels + (levels == 1 ? " level" : " levels"));
        if (bundle) parts.add("a supply bundle");
        return parts;
    }

    /** The reward as lines broken only between its parts ("+14 reputation" never splits), each part wrapped if wider than a line. */
    private static void rewardLines(List<Line> out, int coins, int rep, int levels, boolean bundle, int textW, ToIntFunction<String> width) {
        List<String> parts = rewardParts(coins, rep, levels, bundle);
        if (parts.isEmpty()) {
            wrap(out, "Reward: none", Tone.BODY, textW, width);
            return;
        }
        String line = "Reward:";
        for (int i = 0; i < parts.size(); i++) {
            String piece = parts.get(i) + (i < parts.size() - 1 ? "," : "");
            String joined = line + " " + piece;
            if (width.applyAsInt(joined) <= textW) {
                line = joined;
                continue;
            }
            out.add(new Line(line, Tone.BODY));
            line = piece;
            if (width.applyAsInt(line) > textW) {
                List<String> broken = wrap(line, textW, width);
                for (int k = 0; k < broken.size() - 1; k++) out.add(new Line(broken.get(k), Tone.BODY));
                line = broken.get(broken.size() - 1);
            }
        }
        out.add(new Line(line, Tone.BODY));
    }

    private static void wrap(List<Line> out, String text, Tone tone, int maxWidth, ToIntFunction<String> width) {
        for (String line : wrap(text, maxWidth, width)) out.add(new Line(line, tone));
    }

    /**
     * {@code text} broken at spaces into lines at most {@code maxWidth} wide by {@code width}'s measure; a single
     * word wider than the line is split mid-word rather than overflowing. Empty text gives no lines.
     */
    static List<String> wrap(String text, int maxWidth, ToIntFunction<String> width) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) return lines;
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (width.applyAsInt(candidate) <= maxWidth) {
                line = new StringBuilder(candidate);
                continue;
            }
            if (!line.isEmpty()) lines.add(line.toString());
            line = new StringBuilder();
            while (width.applyAsInt(word) > maxWidth && word.length() > 1) {
                int cut = word.length() - 1;
                while (cut > 1 && width.applyAsInt(word.substring(0, cut)) > maxWidth) cut--;
                lines.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            line.append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }
}
