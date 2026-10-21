package dev.sirbepy.mc.almanac.trade;

import dev.sirbepy.mc.almanac.AlmanacService;
import dev.sirbepy.mc.almanac.model.Piece;
import dev.sirbepy.mc.core.gui.Icons;
import dev.sirbepy.mc.core.gui.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The shared trade screen, one {@link Menu} per player: your offer left, theirs right, the confirm button in
 * the middle column and your own tradable pieces underneath. Every slot is an icon with an action and the
 * menu listener cancels every raw click, so no item can be moved in or out of it.
 */
final class TradeMenus {

    static final int[] MY_SLOTS = columns(0);
    static final int[] THEIR_SLOTS = columns(5);
    static final int OFFER_SLOTS = 16;
    static final int STATUS_SLOT = 4;
    static final int CONFIRM_SLOT = 13;
    static final int CANCEL_SLOT = 31;
    static final int[] PICKER_SLOTS = {36, 37, 38, 39, 40, 41, 42, 43, 45, 46, 47, 48, 49, 50, 51, 52};
    static final int PREVIOUS_SLOT = 44;
    static final int NEXT_SLOT = 53;

    private static final TextColor LORE = NamedTextColor.GRAY;
    private static final TextColor HIGHLIGHT = NamedTextColor.GREEN;

    private final AlmanacService service;
    private final TradeManager manager;

    TradeMenus(AlmanacService service, TradeManager manager) {
        this.service = service;
        this.manager = manager;
    }

    /** Four columns by four rows: the slot numbers of one side's offer block. */
    private static int[] columns(int firstColumn) {
        int[] slots = new int[OFFER_SLOTS];
        for (int i = 0; i < OFFER_SLOTS; i++) {
            slots[i] = (i / 4) * 9 + firstColumn + i % 4;
        }
        return slots;
    }

    Menu render(TradeSession session, UUID viewer) {
        UUID partner = session.partnerOf(viewer);
        Player partnerPlayer = Bukkit.getPlayer(partner);
        String partnerName = partnerPlayer == null ? "?" : partnerPlayer.getName();
        Menu menu = new Menu(6, Component.text("Almanac trade: " + partnerName));
        Map<String, Integer> mine = session.offerOf(viewer);

        int slot = 0;
        for (Map.Entry<String, Integer> offered : mine.entrySet()) {
            Piece piece = service.catalog().piece(offered.getKey()).orElse(null);
            if (piece == null || slot >= OFFER_SLOTS) {
                continue;
            }
            ItemStack icon = pieceIcon(piece, offered.getValue(), List.of("Your offer: x" + offered.getValue(), "!Click: take one back, shift-click: take all back"));
            menu.set(MY_SLOTS[slot++], icon, (shown, click) -> manager.retract(viewer, piece.id(), click.isShiftClick() ? Integer.MAX_VALUE : 1));
        }
        slot = 0;
        for (Map.Entry<String, Integer> offered : session.offerOf(partner).entrySet()) {
            Piece piece = service.catalog().piece(offered.getKey()).orElse(null);
            if (piece != null && slot < OFFER_SLOTS) {
                menu.set(THEIR_SLOTS[slot++], pieceIcon(piece, offered.getValue(), List.of(partnerName + " offers: x" + offered.getValue())));
            }
        }

        menu.set(STATUS_SLOT, Icons.named(new ItemStack(Material.PAPER), "Trading with " + partnerName, NamedTextColor.GOLD,
                List.of(session.isConfirmed(partner) ? "!" + partnerName + " has confirmed" : partnerName + " has not confirmed yet",
                        "Changing an offer clears both confirmations."), LORE, HIGHLIGHT));
        boolean confirmed = session.isConfirmed(viewer);
        menu.set(CONFIRM_SLOT, Icons.named(new ItemStack(confirmed ? Material.LIME_CONCRETE : Material.LIME_DYE),
                confirmed ? "Confirmed" : "Confirm", NamedTextColor.GREEN,
                List.of(confirmed ? "Waiting for " + partnerName + ". Click to take it back." : "!Click to confirm this trade"), LORE, HIGHLIGHT),
                (shown, click) -> manager.confirm(viewer));
        menu.set(CANCEL_SLOT, Icons.named(new ItemStack(Material.BARRIER), "Cancel trade", NamedTextColor.RED,
                List.of("Nothing changes if you cancel."), LORE, HIGHLIGHT), (shown, click) -> manager.cancel(viewer));

        addPicker(menu, session, viewer);
        menu.frame(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    private void addPicker(Menu menu, TradeSession session, UUID viewer) {
        Map<String, Integer> mine = session.offerOf(viewer);
        List<Piece> pickable = new ArrayList<>();
        for (Piece piece : service.catalog().pieces()) {
            if (service.tradable(viewer, piece.id()) - mine.getOrDefault(piece.id(), 0) > 0) {
                pickable.add(piece);
            }
        }
        int pages = Math.max(1, (pickable.size() + PICKER_SLOTS.length - 1) / PICKER_SLOTS.length);
        int page = Math.min(session.page(viewer), pages - 1);
        for (int i = 0; i < PICKER_SLOTS.length && page * PICKER_SLOTS.length + i < pickable.size(); i++) {
            Piece piece = pickable.get(page * PICKER_SLOTS.length + i);
            int available = service.tradable(viewer, piece.id()) - mine.getOrDefault(piece.id(), 0);
            menu.set(PICKER_SLOTS[i], pieceIcon(piece, available, List.of("Spare copies: " + available,
                    "!Click: offer one, shift-click: offer all")),
                    (shown, click) -> manager.offer(viewer, piece.id(), click.isShiftClick() ? Integer.MAX_VALUE : 1));
        }
        if (page > 0) {
            menu.set(PREVIOUS_SLOT, Icons.named(new ItemStack(Material.ARROW), "Previous page", NamedTextColor.WHITE, List.of(), LORE, HIGHLIGHT),
                    (shown, click) -> manager.turnPage(viewer, -1));
        }
        if (page < pages - 1) {
            menu.set(NEXT_SLOT, Icons.named(new ItemStack(Material.ARROW), "Next page", NamedTextColor.WHITE, List.of(), LORE, HIGHLIGHT),
                    (shown, click) -> manager.turnPage(viewer, 1));
        }
    }

    private static ItemStack pieceIcon(Piece piece, int amount, List<String> extra) {
        List<String> lore = new ArrayList<>();
        lore.add(piece.description());
        lore.add("Tier: " + piece.tier().key());
        lore.addAll(extra);
        ItemStack icon = Icons.named(new ItemStack(piece.icon()), piece.name(), piece.tier().color(), lore, LORE, HIGHLIGHT);
        icon.setAmount(Math.max(1, Math.min(amount, icon.getMaxStackSize())));
        return icon;
    }
}
