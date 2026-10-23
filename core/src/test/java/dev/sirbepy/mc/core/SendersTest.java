package dev.sirbepy.mc.core;

import org.bukkit.command.RemoteConsoleCommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SendersTest {

    private ServerMock server;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void theConsoleAndRconCountButAnOpDoesNot() {
        assertTrue(Senders.isConsole(server.getConsoleSender()));
        // MockBukkit has no RCON sender, so a bare proxy stands in for one.
        RemoteConsoleCommandSender rcon = (RemoteConsoleCommandSender) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{RemoteConsoleCommandSender.class}, (proxy, method, args) -> null);
        assertTrue(Senders.isConsole(rcon));
        var op = server.addPlayer();
        op.setOp(true);
        assertFalse(Senders.isConsole(op));
    }
}
