package dev.sirbepy.mc.treemod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Almanac as a read-only screen in the same walnut-and-gold panel as {@link GuildScreen}: category
 * tabs on top, the selected category's sets as the base class's row column, and the selected set's pieces
 * to the right. A locked piece shows a barrier icon and the server's vague hint only. Nothing is sent
 * back to the server; the layout and hit-testing live in {@link AlmanacLayout}.
 */
public final class AlmanacScreen extends ScaledRowScreen {

    private static final List<String> FOOTER = List.of(
            "Titles and auras: /almanac prestige",
            "Trade spares: /almanac trade <player>");

    private final AlmanacData data;
    private final Map<String, ItemStack> items = new HashMap<>();
    private int category, set;

    public AlmanacScreen(AlmanacData data) {
        super(Component.literal("Almanac"));
        this.data = data;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private List<AlmanacData.PieceSet> sets() {
        return AlmanacLayout.setsOf(data, category);
    }

    private AlmanacData.PieceSet selectedSet() {
        List<AlmanacData.PieceSet> sets = sets();
        return sets.isEmpty() ? null : sets.get(AlmanacLayout.clamp(set, sets.size()));
    }

    @Override
    protected int panelWidth() {
        return AlmanacLayout.W;
    }

    @Override
    protected int computeHeight() {
        return AlmanacLayout.height(data);
    }

    @Override
    protected int rowCount() {
        return sets().size();
    }

    @Override
    protected int rowX() {
        return AlmanacLayout.SET_X;
    }

    @Override
    protected int rowWidth() {
        return AlmanacLayout.SET_W;
    }

    @Override
    protected int rowHeight() {
        return AlmanacLayout.SET_H;
    }

    @Override
    protected int rowGap() {
        return AlmanacLayout.SET_GAP;
    }

    @Override
    protected int rowsTop() {
        return AlmanacLayout.BODY_TOP;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        place();
        double mx = localX(mouseX), my = localY(mouseY);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);

        TreeScreen.frame(g, AlmanacLayout.W, panelHeight);
        g.text(font, "Almanac", 12, AlmanacLayout.TITLE_Y, TreeScreen.BRIGHT_GOLD, true);

        List<AlmanacData.Category> categories = data.categories();
        int hoveredTab = AlmanacLayout.tabAt(mx, my, categories.size());
        int selectedCategory = AlmanacLayout.clamp(category, categories.size());
        for (int i = 0; i < categories.size(); i++) {
            int tx = AlmanacLayout.tabX(i, categories.size()), tw = AlmanacLayout.tabWidth(categories.size());
            int ty = AlmanacLayout.TABS_Y;
            boolean selected = i == selectedCategory;
            g.fill(tx, ty, tx + tw, ty + AlmanacLayout.TAB_H, selected ? TreeScreen.BRIGHT_GOLD : TreeScreen.GOLD);
            g.fill(tx + 1, ty + 1, tx + tw - 1, ty + AlmanacLayout.TAB_H - 1,
                    selected || i == hoveredTab ? 0xFF5D4936 : 0xFF4A3A2C);
            g.centeredText(font, categories.get(i).name(), tx + tw / 2, ty + AlmanacLayout.TAB_H / 2 - 4,
                    selected ? TreeScreen.BRIGHT_GOLD : TreeScreen.TEXT);
        }

        List<AlmanacData.PieceSet> sets = sets();
        int selectedSet = AlmanacLayout.clamp(set, sets.size());
        int hoveredSet = rowAt(mx, my);
        for (int i = 0; i < sets.size(); i++) {
            AlmanacData.PieceSet s = sets.get(i);
            int ry = rowY(i), rx = AlmanacLayout.SET_X, rw = AlmanacLayout.SET_W;
            g.fill(rx, ry, rx + rw, ry + AlmanacLayout.SET_H, i == selectedSet ? TreeScreen.BRIGHT_GOLD : TreeScreen.GOLD);
            g.fill(rx + 1, ry + 1, rx + rw - 1, ry + AlmanacLayout.SET_H - 1,
                    i == selectedSet || i == hoveredSet ? 0xFF5D4936 : 0xFF4A3A2C);
            g.text(font, font.plainSubstrByWidth(s.name(), rw - 10), rx + 5, ry + 4, TreeScreen.TEXT, false);
            g.text(font, s.owned() + "/" + s.total() + (s.complete() ? " Complete" : ""), rx + 5, ry + 14,
                    s.complete() ? TreeScreen.GREEN : TreeScreen.TEXT_DIM, false);
        }

        AlmanacData.PieceSet current = selectedSet();
        int hoveredPiece = -1;
        if (current != null) {
            if (current.bonus() != null && !current.bonus().isEmpty()) {
                g.text(font, font.plainSubstrByWidth(current.bonus(), AlmanacLayout.PIECE_W),
                        AlmanacLayout.PIECE_X, AlmanacLayout.BODY_TOP + 2, TreeScreen.TEXT_DIM, false);
            }
            hoveredPiece = AlmanacLayout.pieceAt(mx, my, current.pieces().size());
            for (int i = 0; i < current.pieces().size(); i++) {
                drawPiece(g, current.pieces().get(i), i, i == hoveredPiece);
            }
        }
        int footerY = AlmanacLayout.footerY(panelHeight);
        for (int i = 0; i < FOOTER.size(); i++) {
            g.text(font, FOOTER.get(i), AlmanacLayout.SET_X, footerY + i * AlmanacLayout.FOOTER_LINE_H, TreeScreen.TEXT_DIM, false);
        }
        g.pose().popMatrix();

        List<String> tooltip = null;
        if (hoveredSet >= 0 && sets.get(hoveredSet).bonus() != null && !sets.get(hoveredSet).bonus().isEmpty()) {
            tooltip = List.of(sets.get(hoveredSet).bonus());
        } else if (hoveredPiece >= 0) {
            tooltip = pieceTooltip(current.pieces().get(hoveredPiece));
        }
        if (tooltip != null && !tooltip.isEmpty()) {
            List<FormattedCharSequence> wrapped = new ArrayList<>();
            for (String line : tooltip) wrapped.addAll(font.split(Component.literal(line), TreeScreen.TOOLTIP_WIDTH));
            g.setTooltipForNextFrame(font, wrapped, mouseX, mouseY);
        }
    }

    private void drawPiece(GuiGraphicsExtractor g, AlmanacData.Piece piece, int index, boolean hovered) {
        int px = AlmanacLayout.PIECE_X, pw = AlmanacLayout.PIECE_W, py = AlmanacLayout.pieceY(index);
        boolean owned = piece.count() > 0;
        g.fill(px, py, px + pw, py + AlmanacLayout.PIECE_H, owned ? TreeScreen.GOLD : TreeScreen.GOLD_SHADE);
        g.fill(px + 1, py + 1, px + pw - 1, py + AlmanacLayout.PIECE_H - 1, hovered ? 0xFF5D4936 : 0xFF4A3A2C);
        g.item(owned ? item(piece.icon()) : item(null), px + 4, py + 4);
        int textX = px + 26;
        // Right-aligned duplicate count, so the name is clipped before it can run under it.
        String count = piece.count() > 1 ? "x" + piece.count() : "";
        int nameWidth = pw - 30 - (count.isEmpty() ? 4 : font.width(count) + 8);
        g.text(font, font.plainSubstrByWidth(piece.name(), nameWidth), textX, py + 4, AlmanacLayout.pieceColor(piece), false);
        if (!count.isEmpty()) {
            g.text(font, count, px + pw - 4 - font.width(count), py + 4, TreeScreen.TEXT, false);
        }
        String second = owned ? (piece.soulbound() ? "Soulbound" : "") : (piece.hint() == null ? "Locked" : piece.hint());
        if (!second.isEmpty()) {
            g.text(font, font.plainSubstrByWidth(second, pw - 30), textX, py + 14, TreeScreen.TEXT_DIM, false);
        }
    }

    private static List<String> pieceTooltip(AlmanacData.Piece piece) {
        List<String> lines = new ArrayList<>();
        if (piece.count() > 0) {
            if (piece.description() != null && !piece.description().isEmpty()) lines.add(piece.description());
        } else if (piece.hint() != null && !piece.hint().isEmpty()) {
            lines.add("Found " + piece.hint());
        }
        return lines;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        place();
        if (event.button() == TreeScreen.LEFT_BUTTON) {
            double mx = localX(event.x()), my = localY(event.y());
            int tab = AlmanacLayout.tabAt(mx, my, data.categories().size());
            if (tab >= 0) {
                if (tab != category) set = 0;
                category = tab;
                return true;
            }
            int row = rowAt(mx, my);
            if (row >= 0) {
                set = row;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private ItemStack item(String id) {
        return items.computeIfAbsent(id == null ? "minecraft:barrier" : id, key -> {
            Identifier parsed = Identifier.tryParse(key);
            return parsed == null ? new ItemStack(Items.BARRIER) : new ItemStack(BuiltInRegistries.ITEM.getValue(parsed));
        });
    }
}
