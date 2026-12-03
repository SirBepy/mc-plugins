package dev.sirbepy.mc.treemod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Guild's main screen as the "wide board" (Joe picked it from the 2026-11-27 mockup): your daily and
 * weekly contracts as compact rows on the left, the server-wide bounty and Grand Quest and your promotion
 * progress as bigger cards on the right, each with an item icon, a progress bar, its reward and a
 * ready/done badge, in the same walnut-and-gold panel as {@link GuildScreen}. Used only when the server
 * sent a {@link GuildData.Board}; {@link GuildScreen} stays the fallback for every other screen and for a
 * server without one. Placement and hit-testing are {@link BoardLayout}. A left-click on a contract, event
 * or promotion card opens it in place (one at a time, {@link BoardDetail}: the full quest text, then the
 * essentials, then a button when there is something to send) instead of a hover tooltip; click requests
 * come from the snapshot's flat rows, found by each cell's id, so this screen holds no Guild rules.
 */
public final class GuildBoardScreen extends ScaledRowScreen {

    static final int DAILY = 0xFF6CB4EE, WEEKLY = 0xFFB48CFF, BOUNTY = 0xFFE5594F, GRAND = 0xFF6FD36F,
            COMMISSION = 0xFFCD7F32, ACTIVITY = 0xFFE5A74F;
    static final int CARD = 0xFF4A3A2C, CARD_HOVER = 0xFF5D4936, READY_CARD = 0xFF3F4A2E, READY_HOVER = 0xFF4B5A35;
    static final int BAR_BG = 0xFF1F1915, BAR_EDGE = 0xFF0E0B09, DONE_TEXT = 0xFF8C8070, DONE_ACCENT = 0xFF5C4C3A;
    static final int REP_BLUE = 0xFF8FD4FF, COIN = 0xFFF6CC62, COIN_SHADE = 0xFFB8892E, HINT = 0xFF8F8268;
    static final int CLAIM_BG = 0xFF7CFC7C, CLAIM_TEXT = 0xFF14301A, DONE_BG = 0xFF3A342C;
    static final int ACTION_BG = 0xFF2D4A2B, ACTION_HOVER = 0xFF3A5E36, ACTION_DOWN = 0xFF223A21, ACTION_TEXT = 0xFFE8F5DF;
    /** True from a left press on the open card's action button until the mouse is released; drives its pressed look. */
    private boolean actionDown;

    private final GuildData data;
    private final GuildData.Board board;
    private BoardLayout.Layout layout;
    /** The row id of the one card showing its detail ("" when none) and that detail; in memory only, a fresh snapshot closes it. */
    private String open = "";
    private BoardDetail.Detail detail;
    private final Map<String, GuildData.Row> rows = new HashMap<>();
    private final Map<String, ItemStack> items = new HashMap<>();

    public GuildBoardScreen(GuildData data) {
        super(Component.literal(data.title()));
        this.data = data;
        this.board = data.board();
        this.layout = BoardLayout.of(board);
        for (GuildData.Row row : data.rows()) rows.put(row.id(), row);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected int panelWidth() {
        return BoardLayout.W;
    }

    @Override
    protected int computeHeight() {
        return layout.height();
    }

    // The base class's single-column row hit test is unused: the two columns are hit-tested by BoardLayout.
    @Override
    protected int rowCount() {
        return 0;
    }

    @Override
    protected int rowX() {
        return 0;
    }

    @Override
    protected int rowWidth() {
        return 0;
    }

    @Override
    protected int rowHeight() {
        return 0;
    }

    @Override
    protected int rowGap() {
        return 0;
    }

    @Override
    protected int rowsTop() {
        return 0;
    }

    private boolean clickable(String id) {
        GuildData.Row row = rows.get(id);
        return row != null && row.clickable();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        place();
        double mx = localX(mouseX), my = localY(mouseY);
        BoardLayout.Cell hovered = layout.cellAt(mx, my);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);

        TreeScreen.frame(g, BoardLayout.W, panelHeight);
        for (BoardLayout.Cell cell : layout.cells()) {
            boolean hot = cell == hovered && (clickable(cell.id()) || BoardLayout.expandable(cell.kind()));
            switch (cell.kind()) {
                case HEADER -> header(g, cell);
                case DAILY_SECTION -> section(g, cell, "TODAY", DAILY, BoardLayout.dailySummary(board.dailies()));
                case WEEKLY_SECTION -> section(g, cell, "THIS WEEK", WEEKLY, "");
                // Doubles as the one hint that the cards open on click.
                case EVENTS_SECTION -> section(g, cell, "SERVER EVENTS", BOUNTY, "click a card");
                case PROMO_SECTION -> section(g, cell, "PROMOTION", TreeScreen.BRIGHT_GOLD,
                        board.next().isEmpty() ? "" : "to " + board.next() + "-Rank");
                case DAILY -> compact(g, cell, board.dailies().get(cell.index()), DAILY, hot);
                case WEEKLY -> compact(g, cell, board.weekly(), WEEKLY, hot);
                case BOUNTY -> bounty(g, cell, board.bounty(), hot);
                case GRAND -> grand(g, cell, board.grand(), hot);
                case FEATURED -> featured(g, cell, board.featured(), hot);
                case ACTIVITY -> activity(g, cell, board.activity());
                case TRIAL -> trial(g, cell, board.trial(), hot);
                case COMMISSIONS_BUTTON -> button(g, cell, Items.BELL, "Commissions (" + board.commissions() + ")", COMMISSION, hot);
                case INFO_BUTTON -> button(g, cell, Items.BOOK, "The Guild", TreeScreen.GOLD, hot);
                case OFFICE_BUTTON -> button(g, cell, Items.LECTERN, "Guildmaster's Office", TreeScreen.BRIGHT_GOLD, hot);
                case WARP_HINT -> hint(g, cell);
            }
            if (isOpen(cell)) body(g, cell, mx, my);
        }
        g.pose().popMatrix();

        // The cards that expand on click carry their text in the card itself; a tooltip stays only for the
        // header and the footer buttons, whose lines are short.
        if (hovered != null && !BoardLayout.expandable(hovered.kind()) && rows.containsKey(hovered.id())) {
            GuildScreen.tooltip(g, font, rows.get(hovered.id()).lines(), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        place();
        double mx = localX(event.x()), my = localY(event.y());
        BoardLayout.Cell cell = layout.cellAt(mx, my);
        if (cell != null && BoardLayout.expandable(cell.kind())) {
            if (event.button() == TreeScreen.LEFT_BUTTON) {
                if (isOpen(cell) && detail.hasAction() && BoardDetail.actionRect(cell).contains(mx, my)) {
                    actionDown = true;
                    if (clickable(cell.id())) GuildScreen.sendClick(data.screen(), cell.id(), event.button());
                } else {
                    toggle(cell);
                }
                return true;
            }
            // Right-click still rerolls a daily: the server owns what it does, the card only opens on left-click.
            if (clickable(cell.id()) && GuildScreen.clickButton(event.button())) {
                GuildScreen.sendClick(data.screen(), cell.id(), event.button());
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }
        if (cell != null && clickable(cell.id()) && GuildScreen.clickButton(event.button())) {
            GuildScreen.sendClick(data.screen(), cell.id(), event.button());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        actionDown = false;
        return super.mouseReleased(event);
    }

    // ---- expanding a card ----

    private boolean isOpen(BoardLayout.Cell cell) {
        return detail != null && !open.isEmpty() && open.equals(cell.id());
    }

    /** Opens {@code cell}'s detail, closing any other (one at a time); a click on the open card closes it. */
    private void toggle(BoardLayout.Cell cell) {
        if (isOpen(cell)) {
            open = "";
            detail = null;
            layout = BoardLayout.of(board);
            return;
        }
        detail = detailFor(cell);
        open = cell.id();
        layout = BoardLayout.of(board, open, detail.height());
    }

    private BoardDetail.Detail detailFor(BoardLayout.Cell c) {
        int textW = BoardDetail.textWidth(c.w());
        List<String> lines = rowLines(c.id());
        return switch (c.kind()) {
            case DAILY -> BoardDetail.contract(c.kind(), board.dailies().get(c.index()), board, lines, textW, font::width);
            case WEEKLY -> BoardDetail.contract(c.kind(), board.weekly(), board, lines, textW, font::width);
            case BOUNTY -> BoardDetail.contract(c.kind(), board.bounty(), board, lines, textW, font::width);
            case FEATURED -> BoardDetail.contract(c.kind(), board.featured(), board, lines, textW, font::width);
            case GRAND -> BoardDetail.grand(board.grand(), textW, font::width);
            case TRIAL -> BoardDetail.trial(board.trial(), board, lines, textW, font::width);
            default -> throw new IllegalStateException("not expandable: " + c.kind());
        };
    }

    private List<String> rowLines(String id) {
        return rows.containsKey(id) ? rows.get(id).lines() : List.of();
    }

    /** The open card's extra body under its normal content: the quest text, the essentials, then the action button. */
    private void body(GuiGraphicsExtractor g, BoardLayout.Cell c, double mx, double my) {
        int top = c.y() + BoardLayout.baseHeight(c.kind());
        g.fill(c.x() + BoardDetail.TEXT_PAD, top, c.x() + c.w() - BoardDetail.TEXT_PAD, top + 1, TreeScreen.GOLD_SHADE);
        int y = top + BoardDetail.PAD_TOP;
        for (BoardDetail.Line line : detail.lines()) {
            int color = switch (line.tone()) {
                case TITLE, TASK -> 0xFFFFE08A;
                case BODY -> TreeScreen.TEXT;
                case DIM -> TreeScreen.TEXT_DIM;
                case GOOD -> CLAIM_BG;
            };
            g.text(font, line.text(), c.x() + BoardDetail.TEXT_PAD, y, color, false);
            y += BoardDetail.LINE_H;
        }
        if (detail.hasAction()) {
            BoardDetail.Rect r = BoardDetail.actionRect(c);
            boolean over = r.contains(mx, my);
            boolean down = over && actionDown;
            // Same recipe as the footer buttons (edge + inner fill), in the board's green: dark fill, light edge.
            g.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), over ? 0xFF9BE08F : TreeScreen.GREEN);
            g.fill(r.x() + 1, r.y() + 1, r.x() + r.w() - 1, r.y() + r.h() - 1,
                    down ? ACTION_DOWN : over ? ACTION_HOVER : ACTION_BG);
            g.centeredText(font, detail.action(), r.x() + r.w() / 2, r.y() + r.h() / 2 - 4 + (down ? 1 : 0), ACTION_TEXT);
        }
    }

    // ---- header and section labels ----

    private void header(GuiGraphicsExtractor g, BoardLayout.Cell c) {
        int fx = c.x(), fy = c.y();
        g.fill(fx - 1, fy - 1, fx + BoardLayout.HEAD_SIZE + 1, fy + BoardLayout.HEAD_SIZE + 1, TreeScreen.GOLD);
        g.fill(fx, fy, fx + BoardLayout.HEAD_SIZE, fy + BoardLayout.HEAD_SIZE, TreeScreen.SLOT_IN);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            PlayerFaceExtractor.extractRenderState(g, mc.player.getSkin(), fx, fy, BoardLayout.HEAD_SIZE);
        }
        int tx = fx + BoardLayout.HEAD_SIZE + 6;
        g.text(font, board.name(), tx, fy + 2, TreeScreen.BRIGHT_GOLD, true);
        int bx = tx + font.width(board.name()) + 5;
        g.fill(bx, fy + 1, bx + 10, fy + 11, board.rankColor());
        g.fill(bx + 1, fy + 2, bx + 9, fy + 10, 0xFF18130F);
        g.centeredText(font, board.rank(), bx + 5, fy + 2, board.rankColor());
        g.text(font, "Adventurer", bx + 14, fy + 2, TreeScreen.TEXT_DIM, false);
        g.text(font, BoardLayout.rankLine(board), tx, fy + 15, TreeScreen.TEXT, false);

        int right = c.x() + c.w();
        rightText(g, BoardLayout.limitsLine(board), right, fy + 2, TreeScreen.TEXT_DIM);
        rightText(g, BoardLayout.rerollLine(board), right, fy + 15, TreeScreen.TEXT_DIM);
        int ly = c.y() + c.h();
        g.fill(BoardLayout.PAD, ly, BoardLayout.W - BoardLayout.PAD, ly + 1, TreeScreen.GOLD);
        g.fill(BoardLayout.PAD, ly + 1, BoardLayout.W - BoardLayout.PAD, ly + 2, TreeScreen.GOLD_SHADE);
    }

    private void section(GuiGraphicsExtractor g, BoardLayout.Cell c, String label, int accent, String right) {
        g.text(font, label, c.x(), c.y() + 2, accent, false);
        int from = c.x() + font.width(label) + 4;
        int to = c.x() + c.w();
        if (!right.isEmpty()) {
            int rw = font.width(right);
            g.text(font, right, to - rw, c.y() + 2, TreeScreen.TEXT_DIM, false);
            to -= rw + 4;
        }
        if (to > from) g.fill(from, c.y() + 6, to, c.y() + 7, dim(accent));
    }

    // ---- compact contract rows (left column) ----

    private void compact(GuiGraphicsExtractor g, BoardLayout.Cell c, GuildData.Entry e, int kindAccent, boolean hot) {
        boolean rare = "rare".equals(e.kind());
        boolean done = "done".equals(e.state()), ready = "ready".equals(e.state());
        int accent = done ? DONE_ACCENT : rare ? TreeScreen.BRIGHT_GOLD : kindAccent;
        card(g, c, accent, ready, hot);
        slot(g, c.x() + 6, c.y() + 3, e.icon());

        int tx = c.x() + BoardLayout.ROW_TEXT_X;
        int right = c.x() + c.w() - BoardLayout.ROW_PAD_R;
        // The top-right corner: parts done for a multi-part contract, else the count; badges and visits need none.
        String parts = BoardLayout.partsText(rowLines(c.id()));
        String corner = ready || done ? "" : !parts.isEmpty() ? parts : e.visit() ? "" : BoardLayout.progressText(e);
        int titleMax = right - Math.max(BoardLayout.ROW_CORNER_W, font.width(corner) + 4) - tx;
        int titleX = tx;
        if (rare) {
            int tw = font.width("RARE") + 4;
            g.fill(tx, c.y() + 2, tx + tw, c.y() + 11, TreeScreen.BRIGHT_GOLD);
            g.text(font, "RARE", tx + 2, c.y() + 2, 0xFF2C241E, false);
            titleX += tw + 3;
            titleMax -= tw + 3;
        }
        String title = BoardLayout.clip(e.title(), titleMax, font::width);
        g.text(font, title, titleX, c.y() + 3, done ? DONE_TEXT : rare ? 0xFFFFE08A : TreeScreen.TEXT, false);
        if (done) g.fill(titleX, c.y() + 7, titleX + font.width(title), c.y() + 8, DONE_TEXT);

        int barW = BoardLayout.compactBarWidth(c.w(), e.coins() > 0 ? font.width(String.valueOf(e.coins())) : 0,
                font.width(BoardLayout.repText(e.repReward())));
        if (e.visit()) {
            g.text(font, BoardLayout.clip(BoardLayout.progressText(e), barW, font::width), tx, c.y() + 13, TreeScreen.TEXT_DIM, false);
        } else {
            bar(g, tx, c.y() + 15, barW, 4, BoardLayout.fill(e.progress(), e.goal(), barW - 2), done ? DONE_ACCENT : accent);
        }

        if (ready) {
            pill(g, "GO", right, c.y() + 2, CLAIM_BG, CLAIM_TEXT);
        } else if (done) {
            pill(g, "DONE", right, c.y() + 2, DONE_BG, DONE_TEXT);
        } else if (!corner.isEmpty()) {
            rightText(g, corner, right, c.y() + 3, TreeScreen.TEXT);
        }
        reward(g, e, right, c.y() + 13, done ? DONE_TEXT : REP_BLUE, done ? DONE_TEXT : COIN);
    }

    // ---- big cards (right column) ----

    private void bounty(GuiGraphicsExtractor g, BoardLayout.Cell c, GuildData.Entry e, boolean hot) {
        boolean done = "done".equals(e.state()), locked = "locked".equals(e.state()), ready = "ready".equals(e.state());
        int accent = done || locked ? DONE_ACCENT : BOUNTY;
        card(g, c, accent, ready, hot);
        slot(g, c.x() + 7, c.y() + 6, e.icon());
        bigText(g, c, "BOUNTY, FIRST WINS", accent, e.title(), done || locked);
        bigBar(g, c, e.progress(), e.goal(), accent, -1);
        String left = done ? "Claimed by " + e.claimedBy()
                : locked ? "Open to " + e.rank() + "-Rank and up"
                : BoardLayout.progressText(e) + (e.endsIn().isEmpty() ? "" : ", ends " + e.endsIn());
        bottom(g, c, left, ready, done || locked ? null : e);
    }

    private void grand(GuiGraphicsExtractor g, BoardLayout.Cell c, GuildData.Grand q, boolean hot) {
        boolean done = "done".equals(q.state()), ready = "ready".equals(q.state());
        int accent = done ? DONE_ACCENT : GRAND;
        card(g, c, accent, ready, hot);
        slot(g, c.x() + 7, c.y() + 6, q.icon());
        bigText(g, c, "GRAND QUEST", accent, q.title(), done);
        bigBar(g, c, q.total(), q.goal(), accent, q.mine());
        String left = BoardLayout.number(q.total()) + "/" + BoardLayout.number(q.goal());
        int right = c.x() + c.w() - 6;
        int by = c.y() + 36;
        if (ready) {
            pill(g, "CLAIM", right, by - 1, CLAIM_BG, CLAIM_TEXT);
        } else if (done) {
            rightText(g, "claimed", right, by, DONE_TEXT);
        } else {
            rightText(g, "yours " + BoardLayout.number(q.mine()), right, by, q.mine() >= q.threshold() ? CLAIM_BG : TreeScreen.TEXT_DIM);
        }
        g.text(font, left, c.x() + 7, by, TreeScreen.TEXT_DIM, false);
    }

    private void featured(GuiGraphicsExtractor g, BoardLayout.Cell c, GuildData.Entry e, boolean hot) {
        boolean locked = "locked".equals(e.state()), ready = "ready".equals(e.state());
        int accent = locked ? DONE_ACCENT : COMMISSION;
        card(g, c, accent, ready, hot);
        slot(g, c.x() + 7, c.y() + 6, "minecraft:bell");
        bigText(g, c, "COMMISSION, FEATURED", accent, e.title(), locked);
        bigBar(g, c, e.progress(), e.goal(), accent, -1);
        bottom(g, c, locked ? "Not open to you" : BoardLayout.progressText(e), ready, locked ? null : e);
    }

    private void trial(GuiGraphicsExtractor g, BoardLayout.Cell c, GuildData.Trial t, boolean hot) {
        String state = t.state();
        boolean ready = "ready".equals(state), max = "max".equals(state);
        int gold = TreeScreen.BRIGHT_GOLD;
        card(g, c, gold, ready, hot);
        slot(g, c.x() + 7, c.y() + 6, "minecraft:shield");
        String tag = "active".equals(state) || ready ? "PROMOTION TRIAL" : max ? "PROMOTION" : "PROMOTION TO " + board.next();
        String title = switch (state) {
            case "locked" -> "Reputation " + BoardLayout.number(board.rep()) + "/" + BoardLayout.number(board.repNext());
            default -> t.label();
        };
        bigText(g, c, tag, gold, title, false);
        int bottomY = c.y() + 36;
        int x = c.x() + 7;
        switch (state) {
            case "locked" -> {
                bigBar(g, c, board.rep(), board.repNext(), gold, -1);
                g.text(font, BoardLayout.clip(board.contracts() + "/" + board.contractsNext() + " contracts, then a trial",
                        c.w() - 14, font::width), x, bottomY, TreeScreen.TEXT_DIM, false);
            }
            case "active", "ready" -> {
                bigBar(g, c, t.progress(), t.goal(), gold, -1);
                if (ready) {
                    pill(g, "CLAIM", c.x() + c.w() - 6, bottomY - 1, CLAIM_BG, CLAIM_TEXT);
                } else {
                    g.text(font, BoardLayout.clip(t.progress() + "/" + t.goal() + (t.endsIn().isEmpty() ? "" : ", ends " + t.endsIn()),
                            c.w() - 14, font::width), x, bottomY, TreeScreen.TEXT_DIM, false);
                }
            }
            case "available" -> {
                bigBar(g, c, 1, 1, gold, -1);
                g.text(font, "Click to begin", x, bottomY, CLAIM_BG, false);
            }
            case "cooldown" -> {
                bigBar(g, c, 1, 1, DONE_ACCENT, -1);
                g.text(font, BoardLayout.clip("The examiner will call you", c.w() - 14, font::width), x, bottomY,
                        TreeScreen.TEXT_DIM, false);
            }
            default -> g.text(font, "The summit of the Guild", x, bottomY, TreeScreen.TEXT_DIM, false);
        }
    }

    private void activity(GuiGraphicsExtractor g, BoardLayout.Cell c, GuildData.Activity a) {
        card(g, c, ACTIVITY, false, false);
        String right = "score " + a.score() + ", " + a.endsIn();
        int rw = font.width(right);
        g.text(font, BoardLayout.clip(a.title() + " (running)", c.w() - rw - 16, font::width), c.x() + 7, c.y() + 3,
                TreeScreen.TEXT, false);
        rightText(g, right, c.x() + c.w() - 4, c.y() + 3, TreeScreen.TEXT_DIM);
    }

    /** The tag and title lines every big card shares, to the right of its icon slot. */
    private void bigText(GuiGraphicsExtractor g, BoardLayout.Cell c, String tag, int accent, String title, boolean dimmed) {
        int tx = c.x() + 30, max = c.w() - 30 - 5;
        g.text(font, BoardLayout.clip(tag, max, font::width), tx, c.y() + 5, accent, false);
        g.text(font, BoardLayout.clip(title, max, font::width), tx, c.y() + 16, dimmed ? DONE_TEXT : TreeScreen.TEXT, false);
    }

    private void bigBar(GuiGraphicsExtractor g, BoardLayout.Cell c, int progress, int goal, int color, int mine) {
        int w = c.w() - 13;
        bar(g, c.x() + 7, c.y() + 28, w, 6, BoardLayout.fill(progress, goal, w - 2), color);
        int tick = BoardLayout.markerX(mine, goal, w - 2);
        if (tick >= 0) g.fill(c.x() + 8 + tick, c.y() + 28, c.x() + 9 + tick, c.y() + 34, 0xFFFFFFFF);
    }

    /** The bottom line: {@code left} clipped to what the reward leaves, then the reward (or CLAIM) on the right. */
    private void bottom(GuiGraphicsExtractor g, BoardLayout.Cell c, String left, boolean ready, GuildData.Entry reward) {
        int by = c.y() + 36;
        int right = c.x() + c.w() - 6;
        int used = 0;
        if (ready) {
            used = right - pill(g, "CLAIM", right, by - 1, CLAIM_BG, CLAIM_TEXT);
        } else if (reward != null) {
            used = right - reward(g, reward, right, by, REP_BLUE, COIN);
        }
        g.text(font, BoardLayout.clip(left, c.w() - 14 - used - 4, font::width), c.x() + 7, by, TreeScreen.TEXT_DIM, false);
    }

    /** The reputation, then the coins to its left, ending at {@code rightX}; returns the left edge. */
    private int reward(GuiGraphicsExtractor g, GuildData.Entry e, int rightX, int y, int repColor, int coinColor) {
        String rep = BoardLayout.repText(e.repReward());
        int x = rightX;
        if (!rep.isEmpty()) x = rightText(g, rep, x, y, repColor);
        if (e.coins() > 0) x = coins(g, e.coins(), rep.isEmpty() ? x : x - BoardLayout.REWARD_GAP, y, coinColor);
        return x;
    }

    // ---- footer ----

    private void button(GuiGraphicsExtractor g, BoardLayout.Cell c, Item icon, String label, int edge, boolean hot) {
        g.fill(c.x(), c.y(), c.x() + c.w(), c.y() + c.h(), edge);
        g.fill(c.x() + 1, c.y() + 1, c.x() + c.w() - 1, c.y() + c.h() - 1, hot ? CARD_HOVER : CARD);
        g.item(new ItemStack(icon), c.x() + 2, c.y() + 2);
        g.text(font, BoardLayout.clip(label, c.w() - 24, font::width), c.x() + 21, c.y() + c.h() / 2 - 4, TreeScreen.TEXT, false);
    }

    private void hint(GuiGraphicsExtractor g, BoardLayout.Cell c) {
        int cx = c.x() + c.w() / 2;
        g.centeredText(font, "Turn in at the Guild Hall:", cx, c.y() + 1, HINT);
        g.centeredText(font, board.warp(), cx, c.y() + 11, HINT);
    }

    // ---- drawing helpers ----

    /** A card's box: gold-shade edge (green when ready, gold under the mouse) with the kind's colour as a 3px stripe. */
    private static void card(GuiGraphicsExtractor g, BoardLayout.Cell c, int accent, boolean ready, boolean hot) {
        int edge = ready ? TreeScreen.GREEN : hot ? TreeScreen.GOLD : TreeScreen.GOLD_SHADE;
        g.fill(c.x(), c.y(), c.x() + c.w(), c.y() + c.h(), edge);
        g.fill(c.x() + 1, c.y() + 1, c.x() + c.w() - 1, c.y() + c.h() - 1,
                ready ? (hot ? READY_HOVER : READY_CARD) : hot ? CARD_HOVER : CARD);
        g.fill(c.x(), c.y(), c.x() + 3, c.y() + c.h(), accent);
    }

    private void slot(GuiGraphicsExtractor g, int x, int y, String icon) {
        g.fill(x, y, x + 18, y + 18, TreeScreen.GOLD_SHADE);
        g.fill(x + 1, y + 1, x + 17, y + 17, TreeScreen.SLOT_IN);
        g.item(item(icon), x + 1, y + 1);
    }

    private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int color) {
        g.fill(x, y, x + w, y + h, BAR_EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, BAR_BG);
        if (fill > 0) g.fill(x + 1, y + 1, x + 1 + Math.min(fill, w - 2), y + h - 1, color);
    }

    /** A badge ending at {@code rightX}; returns its left edge. */
    private int pill(GuiGraphicsExtractor g, String label, int rightX, int y, int bg, int fg) {
        int pw = font.width(label) + 6;
        int px = rightX - pw;
        if (bg == CLAIM_BG) g.fill(px - 1, y - 1, px + pw + 1, y + 11, CLAIM_TEXT);
        g.fill(px, y, px + pw, y + 10, bg);
        g.text(font, label, px + 3, y + 1, fg, false);
        return px;
    }

    /** Text ending at {@code rightX}; returns its left edge. */
    private int rightText(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
        int x = rightX - font.width(s);
        g.text(font, s, x, y, color, false);
        return x;
    }

    /** "35" and a coin ending at {@code rightX}; returns the left edge. */
    private int coins(GuiGraphicsExtractor g, int amount, int rightX, int y, int color) {
        g.fill(rightX - 4, y + 1, rightX - 1, y + 6, color);
        g.fill(rightX - 5, y + 2, rightX, y + 5, color);
        if (color == COIN) g.fill(rightX - 2, y + 4, rightX - 1, y + 5, COIN_SHADE);
        return rightText(g, String.valueOf(amount), rightX - 8, y, color);
    }

    private static int dim(int argb) {
        int r = ((argb >> 16) & 0xFF) * 2 / 5, gr = ((argb >> 8) & 0xFF) * 2 / 5, b = (argb & 0xFF) * 2 / 5;
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }

    private ItemStack item(String id) {
        return items.computeIfAbsent(id == null ? "minecraft:barrier" : id, key -> {
            Identifier parsed = Identifier.tryParse(key);
            return parsed == null ? new ItemStack(Items.BARRIER) : new ItemStack(BuiltInRegistries.ITEM.getValue(parsed));
        });
    }
}
