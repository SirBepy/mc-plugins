package dev.sirbepy.mc.treemod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The Hall of Fame's geometry and text rules in local (unscaled) panel coordinates, free of Minecraft
 * types so placement, hit-testing, scrolling and the no-overflow text are unit-testable (same split as
 * {@link BoardLayout}). Sections of two-column cards under a header, then the back button. {@link #of}
 * lists every cell once; {@link HallScreen} draws and hit-tests from that single list.
 *
 * <p>One card can be open: it spans both columns and grows by its detail (the full text the closed card
 * had to clip), and the cards after it flow on below. When the whole hall is taller than the window even at
 * the smallest readable scale, {@link HallScreen} scrolls it; {@link #scale}, {@link #viewHeight} and
 * {@link #clampScroll} are that arithmetic.
 */
final class HallLayout {

    static final int W = 360, PAD = 10, COL_GAP = 6;
    static final int CARD_W = (W - 2 * PAD - COL_GAP) / 2, CARD_H = 34, ROW_GAP = 3;
    static final int SECTION_H = 13, SECTION_GAP = 2, SECTION_SPACE = 5;
    static final int TITLE_Y = 10, SUBTITLE_Y = 24, SUBTITLE_LINE_H = 10, HEADER_GAP = 8;
    static final int BUTTON_W = 150, BUTTON_H = 20, BUTTON_GAP = 6, BOTTOM_PAD = 10;
    /** The head box and where a card's text starts; the text ends {@link #TEXT_END_PAD} before the card's right edge. */
    static final int HEAD_BOX = 24, HEAD_X = 7, HEAD_Y = 5, TEXT_X = HEAD_X + HEAD_BOX + 5, TEXT_END_PAD = 4;
    /** The smallest scale worth reading at; a taller hall scrolls instead of shrinking further. */
    static final float MIN_SCALE = 0.75f;
    /** Screen margin kept free around the panel, in screen pixels. */
    static final int MARGIN = 8;

    enum Kind { SECTION, CARD, BACK }

    /**
     * One placed element. {@code section} and {@code index} locate a card in the hall's data; {@code id} is
     * the card's id (or {@code back}), empty for a section label, which nothing happens on.
     */
    record Cell(Kind kind, int section, int index, String id, int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    record Layout(List<Cell> cells, int height) {
        Cell cellAt(double x, double y) {
            for (Cell c : cells) {
                if (!c.id().isEmpty() && c.contains(x, y)) return c;
            }
            return null;
        }
    }

    private HallLayout() {
    }

    /** Where the first section starts: under the title and the subtitle lines. */
    static int bodyTop(int subtitleLines) {
        return SUBTITLE_Y + subtitleLines * SUBTITLE_LINE_H + HEADER_GAP;
    }

    /** The text width of a closed card, after the head and before the right edge. */
    static int textWidth(int cardWidth) {
        return cardWidth - TEXT_X - TEXT_END_PAD;
    }

    static Layout of(GuildData.Hall hall, int subtitleLines) {
        return of(hall, subtitleLines, "", 0);
    }

    /**
     * The hall with the card whose id is {@code openId} spanning the full width and grown by {@code openExtra}
     * pixels; an id that matches no card changes nothing. Cards before the open one pair up as usual (an odd
     * one out sits alone in its row), the cards after it start a fresh row.
     */
    static Layout of(GuildData.Hall hall, int subtitleLines, String openId, int openExtra) {
        List<Cell> cells = new ArrayList<>();
        int y = bodyTop(subtitleLines);
        int inner = W - 2 * PAD;
        for (int s = 0; s < hall.sections().size(); s++) {
            GuildData.Section section = hall.sections().get(s);
            if (s > 0) y += SECTION_SPACE;
            cells.add(new Cell(Kind.SECTION, s, 0, "", PAD, y, inner, SECTION_H));
            y += SECTION_H + SECTION_GAP;
            int pending = -1;
            for (int i = 0; i < section.cards().size(); i++) {
                String id = section.cards().get(i).id();
                if (!openId.isEmpty() && openId.equals(id)) {
                    if (pending >= 0) {
                        cells.add(card(s, pending, section, PAD, y, CARD_W, CARD_H));
                        y += CARD_H + ROW_GAP;
                        pending = -1;
                    }
                    int h = CARD_H + openExtra;
                    cells.add(card(s, i, section, PAD, y, inner, h));
                    y += h + ROW_GAP;
                } else if (pending < 0) {
                    pending = i;
                } else {
                    cells.add(card(s, pending, section, PAD, y, CARD_W, CARD_H));
                    cells.add(card(s, i, section, PAD + CARD_W + COL_GAP, y, CARD_W, CARD_H));
                    y += CARD_H + ROW_GAP;
                    pending = -1;
                }
            }
            if (pending >= 0) {
                cells.add(card(s, pending, section, PAD, y, CARD_W, CARD_H));
                y += CARD_H + ROW_GAP;
            }
        }
        y += BUTTON_GAP - ROW_GAP;
        cells.add(new Cell(Kind.BACK, 0, 0, "back", PAD, y, BUTTON_W, BUTTON_H));
        return new Layout(List.copyOf(cells), y + BUTTON_H + BOTTOM_PAD);
    }

    private static Cell card(int s, int i, GuildData.Section section, int x, int y, int w, int h) {
        return new Cell(Kind.CARD, s, i, section.cards().get(i).id(), x, y, w, h);
    }

    // ---- scrolling and scale ----

    /** Fits the width, then the height down to {@link #MIN_SCALE}; below that the hall scrolls instead. Never above 1. */
    static float scale(int windowW, int windowH, int contentH) {
        float byWidth = (windowW - MARGIN) / (float) W;
        float byHeight = (windowH - MARGIN) / (float) contentH;
        return Math.min(1f, Math.min(byWidth, Math.max(byHeight, MIN_SCALE)));
    }

    /** The panel's visible height in local pixels: the whole hall when it fits, else what the window leaves. */
    static int viewHeight(int windowH, float scale, int contentH) {
        // Compared in floats first so a hall that exactly fits never loses a pixel to rounding and scrolls by one.
        if (scale * contentH <= windowH - MARGIN + 0.001f) return contentH;
        return Math.min(contentH, (int) Math.floor((windowH - MARGIN) / scale));
    }

    static int clampScroll(int scroll, int contentH, int viewH) {
        return Math.max(0, Math.min(scroll, Math.max(0, contentH - viewH)));
    }

    /** Where the scrolled body starts in the panel: the header above it stays put and hides what scrolls under it. */
    static int bodyViewTop(int subtitleLines) {
        return bodyTop(subtitleLines) - 3;
    }

    /** The scroll that brings {@code cell} fully into the body's view (below {@code topInset}), moving as little as it can. */
    static int scrollTo(Cell cell, int scroll, int viewH, int contentH, int topInset) {
        int target = scroll;
        if (cell.y() - topInset < target) target = cell.y() - topInset - ROW_GAP;
        else if (cell.y() + cell.h() > target + viewH) target = cell.y() + cell.h() - viewH + ROW_GAP;
        return clampScroll(target, contentH, viewH);
    }

    // ---- text ----

    /** What a closed card says: its title, then who and what, each line later clipped to {@link #textWidth}. */
    record Summary(String title, String holder, String detail) {
    }

    static Summary summary(GuildData.Card c) {
        switch (c.state()) {
            case "held" -> {
                String holder = c.holders().isEmpty() ? "No Guild adventurer" : c.holders().getFirst().name();
                if (c.holders().size() > 1) holder += " +" + (c.holders().size() - 1);
                return new Summary(c.title(), holder, !c.value().isEmpty() ? c.value() : c.when());
            }
            case "earlier" -> {
                return new Summary(c.title(), "Fell before the Guild", "kept records");
            }
            default -> {
                return new Summary(c.title(), "Unclaimed", "");
            }
        }
    }

    /** The first-rank letter ("D") for a first-rank card, empty for every other card. */
    static String rankLetter(GuildData.Card c) {
        return c.id().startsWith("first:") ? c.id().substring("first:".length()) : "";
    }

    /** Whether the card gets the small gold trophy: a held record or a slain dragon. */
    static boolean trophy(GuildData.Card c) {
        return "held".equals(c.state()) && ("record".equals(c.kind()) || "dragon".equals(c.kind()));
    }

    /** What an opened card says in full: every line wrapped to {@code textW}, nothing clipped. */
    static BoardDetail.Detail detail(GuildData.Card c, int textW, ToIntFunction<String> width) {
        List<BoardDetail.Line> out = new ArrayList<>();
        wrap(out, c.title(), BoardDetail.Tone.TITLE, textW, width);
        switch (c.state()) {
            case "held" -> {
                if ("dragon".equals(c.kind())) {
                    wrap(out, "The party that brought it down:", BoardDetail.Tone.TASK, textW, width);
                    for (GuildData.Holder h : c.holders()) wrap(out, "- " + h.name(), BoardDetail.Tone.BODY, textW, width);
                    if (c.holders().isEmpty()) wrap(out, "No Guild adventurer fought it.", BoardDetail.Tone.DIM, textW, width);
                    if (!c.when().isEmpty()) wrap(out, "on " + c.when(), BoardDetail.Tone.DIM, textW, width);
                } else if ("record".equals(c.kind())) {
                    String holder = c.holders().isEmpty() ? "" : c.holders().getFirst().name();
                    wrap(out, "Held by " + holder + ", " + c.value(), BoardDetail.Tone.BODY, textW, width);
                    if (!c.table().isEmpty()) {
                        wrap(out, "The top places:", BoardDetail.Tone.TASK, textW, width);
                        for (String line : c.table()) wrap(out, line, BoardDetail.Tone.BODY, textW, width);
                    }
                    wrap(out, "Records change hands.", BoardDetail.Tone.DIM, textW, width);
                } else {
                    String holder = c.holders().isEmpty() ? "" : c.holders().getFirst().name();
                    wrap(out, "Earned by " + holder, BoardDetail.Tone.BODY, textW, width);
                    if (!c.when().isEmpty()) wrap(out, "on " + c.when(), BoardDetail.Tone.DIM, textW, width);
                    wrap(out, "A first never changes hands.", BoardDetail.Tone.DIM, textW, width);
                }
            }
            case "earlier" -> wrap(out, "It fell before the Guild kept records.", BoardDetail.Tone.DIM, textW, width);
            default -> wrap(out, "Unclaimed. Yet.", BoardDetail.Tone.DIM, textW, width);
        }
        return new BoardDetail.Detail(List.copyOf(out), "");
    }

    private static void wrap(List<BoardDetail.Line> out, String text, BoardDetail.Tone tone, int textW, ToIntFunction<String> width) {
        for (String line : BoardDetail.wrap(text, textW, width)) out.add(new BoardDetail.Line(line, tone));
    }
}
