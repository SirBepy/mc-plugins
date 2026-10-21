package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.data.AlmanacStore;
import dev.sirbepy.mc.almanac.listener.TradeListener;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.trade.TradeLedger;
import dev.sirbepy.mc.almanac.trade.TradeManager;
import dev.sirbepy.mc.core.gui.Menu;
import dev.sirbepy.mc.core.gui.MenuListener;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pair trading: the request handshake, the shared menu, the swap and the rules around it. */
class TradeTest extends AlmanacTestBase {

    private static final long HOUR = 3_600_000L;

    private PlayerMock bob;
    private PlayerMock carol;

    @BeforeEach
    void setUpTrade() {
        var plugin = MockBukkit.createMockPlugin();
        server.getPluginManager().registerEvents(new TradeListener(trades), plugin);
        server.getPluginManager().registerEvents(new MenuListener(), plugin);
        bob = server.addPlayer("Bob");
        carol = server.addPlayer("Carol");
        addresses.put("Alice", "10.0.0.1");
        addresses.put("Bob", "10.0.0.2");
        addresses.put("Carol", "10.0.0.3");
    }

    /** Two copies of a piece, so one is a spare. */
    private void duplicate(PlayerMock player, String pieceId) {
        service.grant(player.getUniqueId(), piece(pieceId));
        service.grant(player.getUniqueId(), piece(pieceId));
    }

    private int count(PlayerMock player, String pieceId) {
        return service.collection(player.getUniqueId()).count(pieceId);
    }

    private Menu menuOf(PlayerMock player) {
        var top = player.getOpenInventory().getTopInventory();
        return top != null && top.getHolder() instanceof Menu menu ? menu : null;
    }

    /** The slot at or after {@code from} whose icon is called {@code name}; picker rows start at 36. */
    private int slot(PlayerMock player, String name, int from) {
        var inventory = menuOf(player).getInventory();
        for (int i = from; i < inventory.getSize(); i++) {
            ItemStack item = inventory.getItem(i);
            if (item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName()
                    && PlainTextComponentSerializer.plainText().serialize(item.getItemMeta().displayName()).equals(name)) {
                return i;
            }
        }
        return -1;
    }

    private void click(PlayerMock player, int slot) {
        assertTrue(slot >= 0, "no such icon on screen");
        menuOf(player).click(slot, ClickType.LEFT);
    }

    private void open() {
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, bob));
        assertEquals(TradeManager.Outcome.OPENED, trades.request(bob, alice));
    }

    private void offerPiece(PlayerMock player, String pieceName) {
        click(player, slot(player, pieceName, 36));
    }

    private void confirm(PlayerMock player) {
        click(player, slot(player, "Confirm", 0) >= 0 ? slot(player, "Confirm", 0) : slot(player, "Confirmed", 0));
    }

    // ---- handshake ----

    @Test
    void answeringARequestOpensTheSameTradeForBothPlayers() {
        open();
        assertNotNull(menuOf(alice));
        assertNotNull(menuOf(bob));
        assertEquals(trades.sessionOf(alice.getUniqueId()), trades.sessionOf(bob.getUniqueId()));
    }

    @Test
    void aRequestAloneOpensNothingAndAsksTheOtherPlayer() {
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, bob));
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertTrue(trades.hasRequest(alice.getUniqueId(), bob.getUniqueId()));
        assertTrue(PlainTextComponentSerializer.plainText().serialize(bob.nextComponentMessage()).contains("Alice wants to trade"));
    }

    @Test
    void askingTwiceDoesNotNotifyTwice() {
        trades.request(alice, bob);
        bob.nextComponentMessage();
        assertEquals(TradeManager.Outcome.ALREADY_SENT, trades.request(alice, bob));
        assertNull(bob.nextComponentMessage());
    }

    @Test
    void crossedRequestsOpenOneSessionNotTwo() {
        trades.request(alice, bob);
        assertEquals(TradeManager.Outcome.OPENED, trades.request(bob, alice));
        assertEquals(TradeManager.Outcome.BUSY_SELF, trades.request(bob, alice));
        assertEquals(TradeManager.Outcome.BUSY_OTHER, trades.request(carol, alice));
    }

    @Test
    void aPlayerAskingTwoPeopleOnlyKeepsTheLastRequest() {
        trades.request(alice, bob);
        trades.request(alice, carol);
        assertEquals(TradeManager.Outcome.SENT, trades.request(bob, alice), "Bob's answer finds no request from Alice any more");
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertEquals(TradeManager.Outcome.OPENED, trades.request(carol, alice));
        assertNotNull(trades.sessionOf(alice.getUniqueId()));
        assertNull(trades.sessionOf(bob.getUniqueId()));
    }

    @Test
    void anUnansweredRequestExpires() {
        trades.request(alice, bob);
        now += service.config().tradeRequestMillis() + 1;
        trades.tick();
        assertFalse(trades.hasRequest(alice.getUniqueId(), bob.getUniqueId()));
        assertEquals(TradeManager.Outcome.SENT, trades.request(bob, alice), "an expired request can't be answered");
    }

    @Test
    void youCannotTradeWithYourself() {
        assertEquals(TradeManager.Outcome.SELF, trades.request(alice, alice));
    }

    // ---- the swap ----

    @Test
    void theSwapHappensOnlyWhenBothConfirmAndMovesOnlyTheOfferedSpares() {
        duplicate(alice, "gt_trowel");
        duplicate(bob, "mb_field_notes");
        open();
        offerPiece(alice, "Worn Trowel");
        offerPiece(bob, "Field Notes");
        confirm(alice);
        assertEquals(2, count(alice, "gt_trowel"), "one confirmation is not enough");
        confirm(bob);

        assertEquals(1, count(alice, "gt_trowel"));
        assertEquals(1, count(bob, "gt_trowel"));
        assertEquals(1, count(bob, "mb_field_notes"));
        assertEquals(1, count(alice, "mb_field_notes"));
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertNull(menuOf(alice));
        assertNull(menuOf(bob));
    }

    @Test
    void theSingleCopyOfAPieceIsNeverOffered() {
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        duplicate(bob, "mb_field_notes");
        open();
        assertEquals(-1, slot(alice, "Worn Trowel", 36), "a single copy is not on the picker");
        trades.offer(alice.getUniqueId(), "gt_trowel", 1);
        assertTrue(trades.sessionOf(alice.getUniqueId()).offerOf(alice.getUniqueId()).isEmpty());
    }

    @Test
    void aSoulboundPieceIsNeverTradableEvenAsADuplicate() {
        YamlConfiguration sets = new YamlConfiguration();
        sets.set("sets.s.category", "farming");
        sets.set("sets.s.name", "S");
        sets.set("sets.s.pieces", java.util.List.of(
                Map.of("id", "bound", "name", "Bound", "tier", "common", "icon", "STICK", "soulbound", true),
                Map.of("id", "free", "name", "Free", "tier", "common", "icon", "STICK")));
        service.reload(Catalog.parse(sets, Logger.getLogger("t")), config);
        service.grant(alice.getUniqueId(), catalog().piece("bound").orElseThrow());
        service.grant(alice.getUniqueId(), catalog().piece("bound").orElseThrow());
        service.grant(alice.getUniqueId(), catalog().piece("free").orElseThrow());
        service.grant(alice.getUniqueId(), catalog().piece("free").orElseThrow());
        assertEquals(0, service.tradable(alice.getUniqueId(), "bound"));
        assertEquals(1, service.tradable(alice.getUniqueId(), "free"));
    }

    private Catalog catalog() {
        return service.catalog();
    }

    @Test
    void completingTheSetsOnlyCopyKeepsItOwnedSoABonusIsNeverTradedAway() {
        giveSet(alice, "green_thumb");
        service.grant(alice.getUniqueId(), piece("gt_trowel"));
        assertEquals(1, service.tradable(alice.getUniqueId(), "gt_trowel"));
        assertEquals(0, service.tradable(alice.getUniqueId(), "gt_seed_pouch"));
        trades.request(alice, bob);
        trades.request(bob, alice);
        trades.offer(alice.getUniqueId(), "gt_trowel", 5);
        assertEquals(1, trades.sessionOf(alice.getUniqueId()).offerOf(alice.getUniqueId()).get("gt_trowel"), "capped at the spare");
        trades.offer(alice.getUniqueId(), "gt_seed_pouch", 1);
        assertEquals(1, trades.sessionOf(alice.getUniqueId()).offerOf(alice.getUniqueId()).size());
    }

    @Test
    void changingAnOfferVoidsBothConfirmations() {
        duplicate(alice, "gt_trowel");
        duplicate(bob, "mb_field_notes");
        open();
        offerPiece(alice, "Worn Trowel");
        offerPiece(bob, "Field Notes");
        confirm(alice);
        var session = trades.sessionOf(alice.getUniqueId());
        assertTrue(session.isConfirmed(alice.getUniqueId()));
        trades.retract(bob.getUniqueId(), "mb_field_notes", 1);
        assertFalse(session.isConfirmed(alice.getUniqueId()), "Alice's yes is gone after Bob's change");
        assertEquals(2, count(alice, "gt_trowel"));
    }

    @Test
    void tradingNothingForNothingIsRefused() {
        open();
        confirm(alice);
        assertFalse(trades.sessionOf(alice.getUniqueId()).isConfirmed(alice.getUniqueId()));
    }

    @Test
    void aGiftWithNothingBackIsAllowed() {
        duplicate(alice, "gt_trowel");
        open();
        offerPiece(alice, "Worn Trowel");
        confirm(alice);
        confirm(bob);
        assertEquals(1, count(alice, "gt_trowel"));
        assertEquals(1, count(bob, "gt_trowel"));
    }

    @Test
    void receivingTheLastMissingPieceCompletesTheSetAndQueuesItsReward() {
        giveSet(bob, "keeper_of_the_herd");
        // Bob misses nothing now; build the case on a set he lacks one piece of.
        service.reset(bob.getUniqueId());
        var pieces = set("keeper_of_the_herd").pieces();
        pieces.stream().skip(1).forEach(p -> service.grant(bob.getUniqueId(), p));
        service.grant(alice.getUniqueId(), pieces.get(0));
        service.grant(alice.getUniqueId(), pieces.get(0));
        open();
        offerPiece(alice, pieces.get(0).name());
        confirm(alice);
        confirm(bob);
        assertTrue(service.hasSet(bob.getUniqueId(), "keeper_of_the_herd"));
        assertTrue(service.collection(bob.getUniqueId()).rewards().isPending("antler_helmet"));
        assertFalse(service.hasSet(alice.getUniqueId(), "keeper_of_the_herd"));
    }

    @Test
    void theTradeScreenCancelsEveryRawClickSoNothingCanBeLiftedOut() {
        duplicate(alice, "gt_trowel");
        open();
        var view = alice.getOpenInventory();
        var event = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
        server.getPluginManager().callEvent(event);
        assertTrue(event.isCancelled());
        var shift = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 40, ClickType.SHIFT_LEFT, org.bukkit.event.inventory.InventoryAction.MOVE_TO_OTHER_INVENTORY);
        server.getPluginManager().callEvent(shift);
        assertTrue(shift.isCancelled());
    }

    // ---- atomicity ----

    @Test
    void anOfferNoLongerBackedByTheCollectionFailsTheWholeTradeAndStartsNoWait() {
        duplicate(alice, "gt_trowel");
        duplicate(bob, "mb_field_notes");
        open();
        offerPiece(alice, "Worn Trowel");
        offerPiece(bob, "Field Notes");
        confirm(alice);
        // Bob's spare vanishes without an event (a bug elsewhere, or a hand-edited file) before he confirms.
        service.collection(bob.getUniqueId()).remove("mb_field_notes", 1);
        confirm(bob);

        assertEquals(2, count(alice, "gt_trowel"), "Alice lost nothing");
        assertEquals(0, count(bob, "gt_trowel"));
        assertEquals(1, count(bob, "mb_field_notes"));
        assertEquals(0, ledger.remaining(alice.getUniqueId(), bob.getUniqueId(), now, 24 * HOUR));
        assertNull(trades.sessionOf(alice.getUniqueId()));
    }

    @Test
    void aFailedSaveRollsBothCollectionsBack(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        // The players directory is a plain file, so every save fails.
        File blocker = new File(tmp.toFile(), "players");
        Files.writeString(blocker.toPath(), "not a directory");
        AlmanacStore broken = new AlmanacStore(blocker, Logger.getLogger("t"));
        AlmanacService fragile = new AlmanacService(catalog, config, broken);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        broken.get(a).add("gt_trowel", 2);
        broken.get(b).add("mb_field_notes", 2);

        var swap = fragile.swap(a, Map.of("gt_trowel", 1), b, Map.of("mb_field_notes", 1));

        assertFalse(swap.ok());
        assertEquals(2, broken.get(a).count("gt_trowel"));
        assertEquals(0, broken.get(a).count("mb_field_notes"));
        assertEquals(2, broken.get(b).count("mb_field_notes"));
        assertEquals(0, broken.get(b).count("gt_trowel"));
    }

    @Test
    void anAdminResetMidTradeTrimsTheOfferAndVoidsConfirmations() {
        duplicate(alice, "gt_trowel");
        duplicate(bob, "mb_field_notes");
        open();
        offerPiece(alice, "Worn Trowel");
        offerPiece(bob, "Field Notes");
        confirm(bob);
        service.reset(alice.getUniqueId());
        var session = trades.sessionOf(alice.getUniqueId());
        assertTrue(session.offerOf(alice.getUniqueId()).isEmpty());
        assertFalse(session.isConfirmed(bob.getUniqueId()));
    }

    // ---- cooldown ----

    private void completeATrade() {
        duplicate(alice, "gt_trowel");
        duplicate(bob, "mb_field_notes");
        open();
        offerPiece(alice, "Worn Trowel");
        offerPiece(bob, "Field Notes");
        confirm(alice);
        confirm(bob);
        assertEquals(1, count(bob, "gt_trowel"));
    }

    @Test
    void aFinishedTradeBlocksTheSamePairFor24HoursInEitherDirection() {
        completeATrade();
        assertEquals(TradeManager.Outcome.COOLDOWN, trades.request(alice, bob));
        assertEquals(TradeManager.Outcome.COOLDOWN, trades.request(bob, alice));
        now += 23 * HOUR;
        assertEquals(TradeManager.Outcome.COOLDOWN, trades.request(alice, bob));
        now += HOUR + 1;
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, bob));
    }

    @Test
    void theWaitBelongsToThePairNotThePlayer() {
        completeATrade();
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, carol));
        assertEquals(TradeManager.Outcome.SENT, trades.request(bob, carol));
    }

    @Test
    void theWaitSurvivesARestart() {
        completeATrade();
        TradeLedger afterRestart = new TradeLedger(new File(dataDir.toFile(), "trades.yml"), Logger.getLogger("t"));
        assertTrue(afterRestart.remaining(bob.getUniqueId(), alice.getUniqueId(), now, 24 * HOUR) > 0);
        assertEquals(0, afterRestart.remaining(alice.getUniqueId(), carol.getUniqueId(), now, 24 * HOUR));
    }

    @Test
    void theWaitSurvivesARelog() {
        completeATrade();
        UUID bobId = bob.getUniqueId();
        bob.disconnect();
        PlayerMock again = new PlayerMock(server, "Bob", bobId);
        server.addPlayer(again);
        assertEquals(TradeManager.Outcome.COOLDOWN, trades.request(alice, again));
    }

    @Test
    void anUnreadableLedgerIsKeptAsideNotOverwritten() throws Exception {
        File file = new File(dataDir.toFile(), "bad-trades.yml");
        Files.writeString(file.toPath(), "pairs: [unclosed");
        new TradeLedger(file, Logger.getLogger("t"));
        assertFalse(file.exists());
        assertTrue(java.util.Arrays.stream(dataDir.toFile().list()).anyMatch(name -> name.startsWith("bad-trades.yml.corrupt-")));
    }

    @Test
    void theLedgerKeyIsTheSortedPairSoOrderDoesNotMatter() {
        assertEquals(TradeLedger.key(alice.getUniqueId(), bob.getUniqueId()), TradeLedger.key(bob.getUniqueId(), alice.getUniqueId()));
    }

    // ---- trades that end without a swap start no wait ----

    private void assertNoWait() {
        assertEquals(0, ledger.remaining(alice.getUniqueId(), bob.getUniqueId(), now, 24 * HOUR));
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, bob));
    }

    @Test
    void closingTheMenuCancelsTheTradeForBothAndStartsNoWait() {
        duplicate(alice, "gt_trowel");
        open();
        offerPiece(alice, "Worn Trowel");
        alice.closeInventory();
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertNull(trades.sessionOf(bob.getUniqueId()));
        assertNull(menuOf(bob), "Bob's window closes too");
        assertEquals(2, count(alice, "gt_trowel"));
        assertNoWait();
    }

    @Test
    void theCancelButtonEndsTheTrade() {
        open();
        click(alice, slot(alice, "Cancel trade", 0));
        assertNull(trades.sessionOf(bob.getUniqueId()));
        assertNoWait();
    }

    @Test
    void leavingMidTradeCancelsItAndForgetsThePlayersRequests() {
        duplicate(alice, "gt_trowel");
        open();
        offerPiece(alice, "Worn Trowel");
        bob.disconnect();
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertNull(menuOf(alice));
        assertEquals(2, count(alice, "gt_trowel"));
        trades.request(carol, alice);
        carol.disconnect();
        assertFalse(trades.hasRequest(carol.getUniqueId(), alice.getUniqueId()));
    }

    @Test
    void anIdleTradeTimesOut() {
        open();
        now += service.config().tradeIdleMillis() + 1;
        trades.tick();
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertNoWait();
    }

    @Test
    void aClickKeepsTheTradeFromTimingOut() {
        duplicate(alice, "gt_trowel");
        open();
        now += service.config().tradeIdleMillis() - 1;
        offerPiece(alice, "Worn Trowel");
        now += service.config().tradeIdleMillis() - 1;
        trades.tick();
        assertNotNull(trades.sessionOf(alice.getUniqueId()));
    }

    @Test
    void aReloadCancelsOpenTrades() {
        open();
        trades.cancelAll();
        assertNull(trades.sessionOf(alice.getUniqueId()));
        assertNull(menuOf(bob));
    }

    // ---- same IP ----

    @Test
    void playersOnTheSameAddressCannotTrade() {
        addresses.put("Bob", "10.0.0.1");
        assertEquals(TradeManager.Outcome.SAME_IP, trades.request(alice, bob));
        assertFalse(trades.hasRequest(alice.getUniqueId(), bob.getUniqueId()));
    }

    @Test
    void theSameAddressRuleCanBeSwitchedOffAndUnknownAddressesAreNotBlocked() {
        addresses.put("Bob", "10.0.0.1");
        YamlConfiguration off = resource("config.yml");
        off.set("trade.block-same-ip", false);
        service.reload(catalog, new AlmanacConfig(off));
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, bob));

        service.reload(catalog, config);
        addresses.remove("Bob");
        assertEquals(TradeManager.Outcome.SENT, trades.request(alice, carol));
        assertEquals(TradeManager.Outcome.SENT, trades.request(carol, bob));
    }
}
