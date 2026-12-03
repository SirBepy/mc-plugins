package dev.sirbepy.mc.treemod;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Every Guild menu (board, commissions, office, members, ledger, titles, Hall of Fame, registration),
 * drawn as one flat list of rows in {@link TreeScreen}'s walnut-and-gold panel ("use the new uis for
 * everything", Joe 2026-10-16) - closer to {@link HubScreen}'s shape than the full talent tree, since
 * every Guild screen is already a flat list in its chest menu too. The panel's height follows the row
 * count and {@link #place()} shrinks the whole thing to fit, same as every other screen this mod draws,
 * so a long screen simply renders smaller rather than scrolling. This flat list is the fallback for the
 * main board ({@link GuildBoardScreen}) and the Hall of Fame ({@link HallScreen}) when the server sent
 * no structured object for them.
 */
public final class GuildScreen extends ScaledRowScreen {

    static final int W = 260;
    static final int ROW_X = 12, ROW_W = W - 24, ROW_H = 20, ROW_GAP = 4;
    static final int SUBTITLE_LINE_H = 10;

    private final GuildData data;

    public GuildScreen(GuildData data) {
        super(Component.literal(data.title()));
        this.data = data;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected int panelWidth() {
        return W;
    }

    @Override
    protected int rowsTop() {
        return 24 + data.subtitle().size() * SUBTITLE_LINE_H + 8;
    }

    @Override
    protected int computeHeight() {
        return rowsTop() + data.rows().size() * (ROW_H + ROW_GAP) + 8;
    }

    @Override
    protected int rowCount() {
        return data.rows().size();
    }

    @Override
    protected int rowX() {
        return ROW_X;
    }

    @Override
    protected int rowWidth() {
        return ROW_W;
    }

    @Override
    protected int rowHeight() {
        return ROW_H;
    }

    @Override
    protected int rowGap() {
        return ROW_GAP;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        place();
        double mx = localX(mouseX), my = localY(mouseY);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);

        TreeScreen.frame(g, W, panelHeight);
        g.text(font, data.title(), 12, 10, TreeScreen.BRIGHT_GOLD, true);
        List<String> subtitle = data.subtitle();
        for (int i = 0; i < subtitle.size(); i++) {
            g.text(font, subtitle.get(i), 12, 24 + i * SUBTITLE_LINE_H, TreeScreen.TEXT_DIM, false);
        }
        int hovered = rowAt(mx, my);
        for (int i = 0; i < data.rows().size(); i++) {
            GuildData.Row row = data.rows().get(i);
            int ry = rowY(i);
            g.fill(ROW_X, ry, ROW_X + ROW_W, ry + ROW_H, row.clickable() ? TreeScreen.GOLD : TreeScreen.GOLD_SHADE);
            g.fill(ROW_X + 1, ry + 1, ROW_X + ROW_W - 1, ry + ROW_H - 1,
                    row.clickable() && i == hovered ? 0xFF5D4936 : 0xFF4A3A2C);
            g.centeredText(font, row.label(), ROW_X + ROW_W / 2, ry + ROW_H / 2 - 4,
                    row.clickable() ? TreeScreen.TEXT : TreeScreen.TEXT_DIM);
        }
        g.pose().popMatrix();

        if (hovered >= 0) tooltip(g, font, data.rows().get(hovered).lines(), mouseX, mouseY);
    }

    /** The row's tooltip lines, shared with {@link GuildBoardScreen}. */
    static void tooltip(GuiGraphicsExtractor g, Font font, List<String> raw, int mouseX, int mouseY) {
        if (raw.isEmpty()) return;
        List<Component> lines = new ArrayList<>();
        for (String line : raw) {
            // "!" marks the highlight line, same convention the chest menus' Icons use.
            boolean highlight = line.startsWith("!");
            String text = highlight ? line.substring(1) : line;
            int color = highlight ? 0xFF7CD67C : 0xFFAAAAAA;
            lines.add(Component.literal(text).withStyle(s -> s.withColor(color & 0xFFFFFF)));
        }
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        for (Component line : lines) wrapped.addAll(font.split(line, TreeScreen.TOOLTIP_WIDTH));
        g.setTooltipForNextFrame(font, wrapped, mouseX, mouseY);
    }

    /** Whether a mouse button is one the server answers: left claims or opens, right rerolls a daily. */
    static boolean clickButton(int button) {
        return button == TreeScreen.LEFT_BUTTON || button == TreeScreen.RIGHT_BUTTON;
    }

    /** Echoes a row's id back to the server, shared with {@link GuildBoardScreen}. */
    static void sendClick(String screen, String rowId, int button) {
        JsonObject request = TreeMod.request("click");
        request.addProperty("screen", screen);
        request.addProperty("row", rowId);
        request.addProperty("button", button == TreeScreen.RIGHT_BUTTON ? "right" : "left");
        TreeMod.sendGuild(request);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        place();
        double mx = localX(event.x()), my = localY(event.y());
        int row = rowAt(mx, my);
        if (row >= 0 && data.rows().get(row).clickable() && clickButton(event.button())) {
            sendClick(data.screen(), data.rows().get(row).id(), event.button());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
}
