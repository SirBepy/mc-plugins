package dev.sirbepy.mc.treemod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;

/**
 * The wide board's geometry and text rules in local (unscaled) panel coordinates, kept free of Minecraft
 * types so the hit-testing and the layout are unit-testable (same split as {@link AlmanacLayout}). Two
 * columns under a header: your contracts on the left, server events and the promotion card on the
 * right, then a footer row of buttons. {@link #of} lists every cell once; {@link GuildBoardScreen}
 * draws and hit-tests from that single list, so a click can never land on something that isn't drawn.
 */
final class BoardLayout {

    static final int W = 388, PAD = 10;
    static final int HEADER_Y = 10, HEADER_H = 28, HEAD_SIZE = 24;
    static final int BODY_TOP = 44;
    static final int LEFT_X = PAD, LEFT_W = 204, COL_GAP = 8;
    static final int RIGHT_X = LEFT_X + LEFT_W + COL_GAP, RIGHT_W = W - PAD - RIGHT_X;
    static final int SECTION_H = 13, SECTION_GAP = 2, SECTION_SPACE = 4;
    static final int ROW_H = 24, ROW_GAP = 2;
    /** Inside a compact row: where its text starts, its right margin and the least room the top-right corner keeps. */
    static final int ROW_TEXT_X = 27, ROW_PAD_R = 4, ROW_CORNER_W = 34;
    /** The coin drawn after an amount takes this much; the gap separates the bar, the coins and the reputation. */
    static final int COIN_ICON_W = 8, REWARD_GAP = 5;
    static final int BIG_H = 46, BIG_GAP = 3;
    static final int NOTE_H = 14;
    static final int FOOTER_GAP = 6, BUTTON_H = 20, BUTTON_GAP = 4, BOTTOM_PAD = 10;

    /** What a {@link Cell} is, so the screen knows how to draw it; the layout only places them. */
    enum Kind {
        HEADER, DAILY_SECTION, WEEKLY_SECTION, DAILY, WEEKLY, EVENTS_SECTION, BOUNTY, GRAND, ACTIVITY, FEATURED,
        PROMO_SECTION, TRIAL, COMMISSIONS_BUTTON, INFO_BUTTON, OFFICE_BUTTON, WARP_HINT
    }

    /**
     * One placed element. {@code id} is the flat row's id the click and the tooltip use; empty for a
     * cell nothing happens on (a section label). {@code index} is the daily's position for {@link Kind#DAILY}.
     */
    record Cell(Kind kind, int index, String id, int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    record Layout(List<Cell> cells, int height) {
        /** The id under the point, or an empty string; the first cell wins and no two cells overlap. */
        String idAt(double x, double y) {
            Cell cell = cellAt(x, y);
            return cell == null ? "" : cell.id();
        }

        Cell cellAt(double x, double y) {
            for (Cell c : cells) {
                if (!c.id().isEmpty() && c.contains(x, y)) return c;
            }
            return null;
        }
    }

    private BoardLayout() {
    }

    /** The cards a click opens in place instead of sending to the server: contracts, server events and the promotion. */
    static boolean expandable(Kind kind) {
        return switch (kind) {
            case DAILY, WEEKLY, BOUNTY, GRAND, FEATURED, TRIAL -> true;
            default -> false;
        };
    }

    /** A card's height while closed. */
    static int baseHeight(Kind kind) {
        return switch (kind) {
            case DAILY, WEEKLY -> ROW_H;
            case ACTIVITY -> NOTE_H;
            default -> BIG_H;
        };
    }

    static Layout of(GuildData.Board b) {
        return of(b, "", 0);
    }

    /**
     * The board with the card whose row id is {@code openId} grown by {@code openExtra} pixels (its expanded
     * body), everything below it in its column pushed down; an id that matches no card changes nothing.
     */
    static Layout of(GuildData.Board b, String openId, int openExtra) {
        List<Cell> cells = new ArrayList<>();
        cells.add(new Cell(Kind.HEADER, 0, "profile", PAD, HEADER_Y, W - 2 * PAD, HEADER_H));

        int ly = BODY_TOP;
        if (!b.dailies().isEmpty() || b.weekly() != null) {
            cells.add(new Cell(Kind.DAILY_SECTION, 0, "", LEFT_X, ly, LEFT_W, SECTION_H));
            ly += SECTION_H + SECTION_GAP;
            for (int i = 0; i < b.dailies().size(); i++) {
                int h = ROW_H + extra(b.dailies().get(i).id(), openId, openExtra);
                cells.add(new Cell(Kind.DAILY, i, b.dailies().get(i).id(), LEFT_X, ly, LEFT_W, h));
                ly += h + ROW_GAP;
            }
        }
        if (b.weekly() != null) {
            ly += SECTION_SPACE;
            cells.add(new Cell(Kind.WEEKLY_SECTION, 0, "", LEFT_X, ly, LEFT_W, SECTION_H));
            ly += SECTION_H + SECTION_GAP;
            int h = ROW_H + extra(b.weekly().id(), openId, openExtra);
            cells.add(new Cell(Kind.WEEKLY, 0, b.weekly().id(), LEFT_X, ly, LEFT_W, h));
            ly += h + ROW_GAP;
        }

        int ry = BODY_TOP;
        if (b.bounty() != null || b.grand() != null || b.activity() != null || b.featured() != null) {
            cells.add(new Cell(Kind.EVENTS_SECTION, 0, "", RIGHT_X, ry, RIGHT_W, SECTION_H));
            ry += SECTION_H + SECTION_GAP;
            if (b.bounty() != null) {
                int h = BIG_H + extra(b.bounty().id(), openId, openExtra);
                cells.add(new Cell(Kind.BOUNTY, 0, b.bounty().id(), RIGHT_X, ry, RIGHT_W, h));
                ry += h + BIG_GAP;
            }
            if (b.grand() != null) {
                int h = BIG_H + extra(b.grand().id(), openId, openExtra);
                cells.add(new Cell(Kind.GRAND, 0, b.grand().id(), RIGHT_X, ry, RIGHT_W, h));
                ry += h + BIG_GAP;
            }
            if (b.featured() != null) {
                int h = BIG_H + extra(b.featured().id(), openId, openExtra);
                cells.add(new Cell(Kind.FEATURED, 0, b.featured().id(), RIGHT_X, ry, RIGHT_W, h));
                ry += h + BIG_GAP;
            }
            if (b.activity() != null) {
                cells.add(new Cell(Kind.ACTIVITY, 0, b.activity().id(), RIGHT_X, ry, RIGHT_W, NOTE_H));
                ry += NOTE_H + BIG_GAP;
            }
        }
        if (b.trial() != null) {
            if (ry > BODY_TOP) ry += SECTION_SPACE;
            cells.add(new Cell(Kind.PROMO_SECTION, 0, "", RIGHT_X, ry, RIGHT_W, SECTION_H));
            ry += SECTION_H + SECTION_GAP;
            int h = BIG_H + extra(b.trial().id(), openId, openExtra);
            cells.add(new Cell(Kind.TRIAL, 0, b.trial().id(), RIGHT_X, ry, RIGHT_W, h));
            ry += h + BIG_GAP;
        }

        int fy = Math.max(ly, ry) + FOOTER_GAP;
        int inner = W - 2 * PAD;
        if (b.office()) {
            int bw = (inner - 2 * BUTTON_GAP) / 3;
            cells.add(new Cell(Kind.COMMISSIONS_BUTTON, 0, "commissions", PAD, fy, bw, BUTTON_H));
            cells.add(new Cell(Kind.INFO_BUTTON, 0, "info", PAD + bw + BUTTON_GAP, fy, bw, BUTTON_H));
            cells.add(new Cell(Kind.OFFICE_BUTTON, 0, "office", PAD + 2 * (bw + BUTTON_GAP), fy, inner - 2 * (bw + BUTTON_GAP), BUTTON_H));
        } else {
            // Two buttons exactly under the left column, the desk hint under the right one.
            int bw = (LEFT_W - BUTTON_GAP) / 2;
            cells.add(new Cell(Kind.COMMISSIONS_BUTTON, 0, "commissions", LEFT_X, fy, bw, BUTTON_H));
            cells.add(new Cell(Kind.INFO_BUTTON, 0, "info", LEFT_X + bw + BUTTON_GAP, fy, LEFT_W - bw - BUTTON_GAP, BUTTON_H));
            cells.add(new Cell(Kind.WARP_HINT, 0, "", RIGHT_X, fy, RIGHT_W, BUTTON_H));
        }
        return new Layout(List.copyOf(cells), fy + BUTTON_H + BOTTOM_PAD);
    }

    private static int extra(String id, String openId, int openExtra) {
        return !openId.isEmpty() && openId.equals(id) ? openExtra : 0;
    }

    // ---- small pure helpers the screen draws with ----

    /** Pixels of a {@code width}-wide bar to fill: none for no progress, at least one for any, all at the goal. */
    static int fill(int progress, int goal, int width) {
        if (goal <= 0 || progress <= 0 || width <= 0) return 0;
        if (progress >= goal) return width;
        return Math.max(1, (int) ((long) progress * width / goal));
    }

    /** Where the "yours" tick sits on the Grand Quest bar, clamped inside it. */
    static int markerX(int mine, int goal, int width) {
        if (goal <= 0 || mine <= 0) return -1;
        return Math.min(width - 1, (int) ((long) mine * width / goal));
    }

    /** {@code text} cut with a trailing "..." so it is at most {@code maxWidth} wide by {@code width}'s measure. */
    static String clip(String text, int maxWidth, ToIntFunction<String> width) {
        if (text == null || text.isEmpty() || width.applyAsInt(text) <= maxWidth) return text == null ? "" : text;
        String dots = "...";
        if (width.applyAsInt(dots) > maxWidth) return "";
        int end = text.length();
        while (end > 0 && width.applyAsInt(text.substring(0, end).stripTrailing() + dots) > maxWidth) end--;
        return text.substring(0, end).stripTrailing() + dots;
    }

    static String number(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** "7/16", or found / not found yet for a visit-once contract. */
    static String progressText(GuildData.Entry e) {
        if (e.visit()) return e.progress() >= e.goal() ? "found" : "not found yet";
        return e.progress() + "/" + e.goal();
    }

    record Parts(int done, int total) {
        boolean multi() {
            return total > 1;
        }
    }

    /**
     * A contract's parts, counted from the "- part" lines of its flat row (a leading "!" marks a met one).
     * A multi-part card counts these because the combined number ("8/9") hides which part is still open.
     */
    static Parts parts(List<String> rowLines) {
        int done = 0, total = 0;
        for (String line : rowLines) {
            if (line.startsWith("!- ")) done++;
            if (line.startsWith("!- ") || line.startsWith("- ")) total++;
        }
        return new Parts(done, total);
    }

    /** "1/2 done" for a multi-part contract's closed row, empty for a single task. */
    static String partsText(List<String> rowLines) {
        Parts p = parts(rowLines);
        return p.multi() ? p.done() + "/" + p.total() + " done" : "";
    }

    static String repText(int reputation) {
        return reputation > 0 ? "+" + number(reputation) + " rep" : "";
    }

    /**
     * The width of a compact row's bar (or visit text): what the reward on the same line leaves it, never
     * more than the room under the title. A text width of 0 means that part of the reward is absent.
     */
    static int compactBarWidth(int cardW, int coinsTextW, int repTextW) {
        int coins = coinsTextW > 0 ? coinsTextW + COIN_ICON_W : 0;
        int reward = coins + repTextW + (coins > 0 && repTextW > 0 ? REWARD_GAP : 0);
        int widest = cardW - ROW_TEXT_X - ROW_PAD_R - ROW_CORNER_W;
        return Math.max(0, Math.min(widest, cardW - ROW_TEXT_X - ROW_PAD_R - reward - REWARD_GAP));
    }

    /** The header's second line: how far the next rank is, or that there is none. */
    static String rankLine(GuildData.Board b) {
        if (b.next().isEmpty()) return "Reputation " + number(b.rep()) + ", the summit of the Guild";
        return "Reputation " + number(b.rep()) + "/" + number(b.repNext()) + " to " + b.next();
    }

    /** The header's right-hand lines: today's earnings against the daily limits, and rerolls left. */
    static String limitsLine(GuildData.Board b) {
        return "Today " + number(b.coinsToday()) + "/" + number(b.coinCap()) + "c, " + b.levelsToday() + "/" + b.levelCap() + "lv";
    }

    static String rerollLine(GuildData.Board b) {
        return "Rerolls left " + b.rerolls();
    }

    /** "3/5 done, 1 ready" over the daily list. */
    static String dailySummary(List<GuildData.Entry> dailies) {
        int done = 0, ready = 0;
        for (GuildData.Entry e : dailies) {
            if ("done".equals(e.state())) done++;
            else if ("ready".equals(e.state())) ready++;
        }
        return done + "/" + dailies.size() + " done" + (ready > 0 ? ", " + ready + " ready" : "");
    }
}
