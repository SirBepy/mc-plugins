package dev.sirbepy.mc.treemod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Guild's Hall of Fame as a trophy hall, drawn when the server sent a {@link GuildData.Hall}: the firsts
 * and the records in sections of two-column cards, each with the holder's skin face (the card's item when
 * nobody holds it yet), the holder and the date or value, and a rank-coloured accent. Left-click opens a card
 * in place with everything its closed form had to clip ({@link HallLayout#detail}), the same pattern as the
 * board's cards; a hall taller than the window at the smallest readable scale scrolls with the mouse wheel.
 * Placement, hit-testing and the text rules are {@link HallLayout}; "Back to the board" echoes the flat
 * row's id so this screen holds no Guild rules.
 */
public final class HallScreen extends ScaledRowScreen {

    private static final int SECTION_FIRSTS = TreeScreen.BRIGHT_GOLD, SECTION_RECORDS = 0xFFE5A74F;
    private static final int UNCLAIMED_ACCENT = GuildBoardScreen.DONE_ACCENT;
    private static final int HELD_TITLE = 0xFFFFE08A;

    private final GuildData data;
    private final GuildData.Hall hall;
    private HallLayout.Layout layout;
    /** The id of the one card showing its detail ("" when none); in memory only, a fresh snapshot closes it. */
    private String open = "";
    private BoardDetail.Detail detail;
    private int scroll;
    private int viewH;
    private final Map<String, ItemStack> items = new HashMap<>();
    /** One unresolved profile per holder: the client resolves it to a skin on its own and caches the result. */
    private final Map<String, ResolvableProfile> profiles = new HashMap<>();

    public HallScreen(GuildData data) {
        super(Component.literal(data.title()));
        this.data = data;
        this.hall = data.hall();
        this.layout = HallLayout.of(hall, data.subtitle().size());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected int panelWidth() {
        return HallLayout.W;
    }

    @Override
    protected int computeHeight() {
        return layout.height();
    }

    // The base class's single-column row hit test is unused: the cards are hit-tested by HallLayout.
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

    /** Scale and place the panel: the whole hall when it fits, else a window-tall viewport the hall scrolls in. */
    @Override
    protected void place() {
        int content = layout.height();
        scale = HallLayout.scale(width, height, content);
        viewH = HallLayout.viewHeight(height, scale, content);
        panelHeight = viewH;
        scroll = HallLayout.clampScroll(scroll, content, viewH);
        left = Math.round((width - HallLayout.W * scale) / 2);
        top = Math.round((height - viewH * scale) / 2);
    }

    /** The cell under a panel-local point, only where it is actually drawn: not in the header, the frame or off the panel. */
    private HallLayout.Cell cellAt(double x, double y) {
        if (x < 4 || x >= HallLayout.W - 4 || y < HallLayout.bodyViewTop(data.subtitle().size()) || y >= panelHeight - 4) return null;
        return layout.cellAt(x, y + scroll);
    }

    private GuildData.Card card(HallLayout.Cell c) {
        return hall.sections().get(c.section()).cards().get(c.index());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        place();
        HallLayout.Cell hovered = cellAt(localX(mouseX), localY(mouseY));
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);

        TreeScreen.frame(g, HallLayout.W, panelHeight);
        g.text(font, data.title(), 12, HallLayout.TITLE_Y, TreeScreen.BRIGHT_GOLD, true);
        for (int i = 0; i < data.subtitle().size(); i++) {
            g.text(font, data.subtitle().get(i), 12, HallLayout.SUBTITLE_Y + i * HallLayout.SUBTITLE_LINE_H, TreeScreen.TEXT_DIM, false);
        }

        // Everything below the header scrolls, clipped under it and inside the frame so a card never draws over either.
        g.enableScissor(4, HallLayout.bodyViewTop(data.subtitle().size()), HallLayout.W - 4, panelHeight - 4);
        g.pose().pushMatrix();
        g.pose().translate(0, -scroll);
        for (HallLayout.Cell cell : layout.cells()) {
            switch (cell.kind()) {
                case SECTION -> section(g, cell);
                case CARD -> card(g, cell, cell == hovered);
                case BACK -> back(g, cell, cell == hovered);
            }
            if (cell.kind() == HallLayout.Kind.CARD && isOpen(cell)) body(g, cell);
        }
        g.pose().popMatrix();
        g.disableScissor();
        scrollbar(g);
        g.pose().popMatrix();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        place();
        HallLayout.Cell cell = cellAt(localX(event.x()), localY(event.y()));
        if (cell != null && event.button() == TreeScreen.LEFT_BUTTON) {
            if (cell.kind() == HallLayout.Kind.BACK) {
                GuildScreen.sendClick(data.screen(), "back", event.button());
            } else {
                toggle(cell);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        place();
        if (layout.height() <= viewH) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        scroll = HallLayout.clampScroll(scroll - (int) Math.signum(scrollY) * 24, layout.height(), viewH);
        return true;
    }

    // ---- opening a card ----

    private boolean isOpen(HallLayout.Cell cell) {
        return detail != null && !open.isEmpty() && open.equals(cell.id());
    }

    /** Opens {@code cell}'s detail, closing any other (one at a time); a click on the open card closes it. */
    private void toggle(HallLayout.Cell cell) {
        if (isOpen(cell)) {
            open = "";
            detail = null;
            layout = HallLayout.of(hall, data.subtitle().size());
            scroll = HallLayout.clampScroll(scroll, layout.height(), viewH);
            return;
        }
        // Wrapped at the open card's full width, which is what the layout gives it.
        detail = HallLayout.detail(card(cell), HallLayout.W - 2 * HallLayout.PAD - 2 * BoardDetail.TEXT_PAD, font::width);
        open = cell.id();
        layout = HallLayout.of(hall, data.subtitle().size(), open, detail.height());
        for (HallLayout.Cell c : layout.cells()) {
            if (c.id().equals(open)) scroll = HallLayout.scrollTo(c, scroll, viewH, layout.height(), HallLayout.bodyViewTop(data.subtitle().size()));
        }
    }

    /** The open card's extra body under its normal content: the full text, wrapped. */
    private void body(GuiGraphicsExtractor g, HallLayout.Cell c) {
        int top = c.y() + HallLayout.CARD_H;
        g.fill(c.x() + BoardDetail.TEXT_PAD, top, c.x() + c.w() - BoardDetail.TEXT_PAD, top + 1, TreeScreen.GOLD_SHADE);
        int y = top + BoardDetail.PAD_TOP;
        for (BoardDetail.Line line : detail.lines()) {
            int color = switch (line.tone()) {
                case TITLE, TASK -> HELD_TITLE;
                case BODY -> TreeScreen.TEXT;
                case DIM -> TreeScreen.TEXT_DIM;
                case GOOD -> GuildBoardScreen.CLAIM_BG;
            };
            g.text(font, line.text(), c.x() + BoardDetail.TEXT_PAD, y, color, false);
            y += BoardDetail.LINE_H;
        }
    }

    // ---- drawing ----

    private void section(GuiGraphicsExtractor g, HallLayout.Cell c) {
        GuildData.Section s = hall.sections().get(c.section());
        int accent = "records".equals(s.id()) ? SECTION_RECORDS : SECTION_FIRSTS;
        g.text(font, s.title(), c.x(), c.y() + 2, accent, false);
        int from = c.x() + font.width(s.title()) + 4;
        int to = c.x() + c.w();
        if (!s.note().isEmpty()) {
            int rw = font.width(s.note());
            g.text(font, s.note(), to - rw, c.y() + 2, TreeScreen.TEXT_DIM, false);
            to -= rw + 4;
        }
        if (to > from) g.fill(from, c.y() + 6, to, c.y() + 7, dim(accent));
    }

    private void card(GuiGraphicsExtractor g, HallLayout.Cell c, boolean hot) {
        GuildData.Card card = card(c);
        boolean held = "held".equals(card.state());
        boolean earlier = "earlier".equals(card.state());
        int accent = held || earlier ? card.color() : UNCLAIMED_ACCENT;
        int edge = hot ? TreeScreen.GOLD : TreeScreen.GOLD_SHADE;
        g.fill(c.x(), c.y(), c.x() + c.w(), c.y() + c.h(), edge);
        g.fill(c.x() + 1, c.y() + 1, c.x() + c.w() - 1, c.y() + c.h() - 1, hot ? GuildBoardScreen.CARD_HOVER : GuildBoardScreen.CARD);
        g.fill(c.x(), c.y(), c.x() + 3, c.y() + HallLayout.CARD_H, accent);

        head(g, c.x() + HallLayout.HEAD_X, c.y() + HallLayout.HEAD_Y, card, held);

        int textX = c.x() + HallLayout.TEXT_X;
        String letter = HallLayout.rankLetter(card);
        boolean badge = !letter.isEmpty() && (held || earlier);
        int right = c.x() + c.w() - HallLayout.TEXT_END_PAD;
        int reserved = badge ? 14 : HallLayout.trophy(card) ? 12 : 0;
        int textW = right - textX - reserved;
        HallLayout.Summary sum = HallLayout.summary(card);
        g.text(font, BoardLayout.clip(sum.title(), textW, font::width), textX, c.y() + 4, held ? HELD_TITLE : TreeScreen.TEXT_DIM, false);
        g.text(font, BoardLayout.clip(sum.holder(), right - textX, font::width), textX, c.y() + 14,
                held ? TreeScreen.TEXT : GuildBoardScreen.DONE_TEXT, false);
        if (!sum.detail().isEmpty()) {
            g.text(font, BoardLayout.clip(sum.detail(), right - textX, font::width), textX, c.y() + 24, TreeScreen.TEXT_DIM, false);
        }
        if (badge) {
            int bx = right - 10;
            g.fill(bx, c.y() + 3, bx + 10, c.y() + 13, card.color());
            g.fill(bx + 1, c.y() + 4, bx + 9, c.y() + 12, 0xFF18130F);
            g.centeredText(font, letter, bx + 5, c.y() + 4, card.color());
        } else if (HallLayout.trophy(card)) {
            trophy(g, right - 8, c.y() + 4);
        }
    }

    /** The holder's skin face, or the card's own item when nobody holds it yet or the uuid is not a player's. */
    private void head(GuiGraphicsExtractor g, int x, int y, GuildData.Card card, boolean held) {
        g.fill(x, y, x + HallLayout.HEAD_BOX, y + HallLayout.HEAD_BOX, TreeScreen.GOLD_SHADE);
        g.fill(x + 1, y + 1, x + HallLayout.HEAD_BOX - 1, y + HallLayout.HEAD_BOX - 1, TreeScreen.SLOT_IN);
        ResolvableProfile profile = held && !card.holders().isEmpty() ? profile(card.holders().getFirst()) : null;
        if (profile != null) {
            PlayerFaceExtractor.extractRenderState(g, profile, x + 2, y + 2, HallLayout.HEAD_BOX - 4);
            return;
        }
        g.item(item(card.icon()), x + 4, y + 4);
        if (!held) g.fill(x + 1, y + 1, x + HallLayout.HEAD_BOX - 1, y + HallLayout.HEAD_BOX - 1, 0xA02C241E);
    }

    /** A small gold cup, pixel by pixel, for a held record or dragon. */
    private static void trophy(GuiGraphicsExtractor g, int x, int y) {
        int gold = TreeScreen.BRIGHT_GOLD, shade = GuildBoardScreen.COIN_SHADE;
        g.fill(x + 1, y, x + 7, y + 4, gold);
        g.fill(x, y + 1, x + 1, y + 3, shade);
        g.fill(x + 7, y + 1, x + 8, y + 3, shade);
        g.fill(x + 2, y + 4, x + 6, y + 5, shade);
        g.fill(x + 3, y + 5, x + 5, y + 7, gold);
        g.fill(x + 1, y + 7, x + 7, y + 8, shade);
    }

    private void back(GuiGraphicsExtractor g, HallLayout.Cell c, boolean hot) {
        g.fill(c.x(), c.y(), c.x() + c.w(), c.y() + c.h(), TreeScreen.GOLD);
        g.fill(c.x() + 1, c.y() + 1, c.x() + c.w() - 1, c.y() + c.h() - 1, hot ? GuildBoardScreen.CARD_HOVER : GuildBoardScreen.CARD);
        g.item(new ItemStack(Items.OAK_DOOR), c.x() + 2, c.y() + 2);
        g.text(font, BoardLayout.clip("Back to the board", c.w() - 24, font::width), c.x() + 21, c.y() + c.h() / 2 - 4, TreeScreen.TEXT, false);
    }

    /** A thin bar on the panel's right edge, only when the hall scrolls. */
    private void scrollbar(GuiGraphicsExtractor g) {
        int content = layout.height();
        if (content <= viewH) return;
        int track = viewH - 12;
        int bar = Math.max(12, track * viewH / content);
        int by = 6 + (track - bar) * scroll / Math.max(1, content - viewH);
        g.fill(HallLayout.W - 6, 6, HallLayout.W - 4, 6 + track, TreeScreen.GOLD_SHADE);
        g.fill(HallLayout.W - 6, by, HallLayout.W - 4, by + bar, TreeScreen.GOLD);
    }

    /** The holder's profile from their uuid, which the client resolves to their real skin (the default one until it has); null for an id that is not a uuid. */
    private ResolvableProfile profile(GuildData.Holder holder) {
        return profiles.computeIfAbsent(holder.id(), id -> {
            try {
                return ResolvableProfile.createUnresolved(UUID.fromString(id));
            } catch (IllegalArgumentException e) {
                return null;
            }
        });
    }

    private ItemStack item(String id) {
        return items.computeIfAbsent(id == null ? "minecraft:barrier" : id, key -> {
            Identifier parsed = Identifier.tryParse(key);
            return parsed == null ? new ItemStack(Items.BARRIER) : new ItemStack(BuiltInRegistries.ITEM.getValue(parsed));
        });
    }

    private static int dim(int argb) {
        int r = ((argb >> 16) & 0xFF) * 2 / 5, gr = ((argb >> 8) & 0xFF) * 2 / 5, b = (argb & 0xFF) * 2 / 5;
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }
}
