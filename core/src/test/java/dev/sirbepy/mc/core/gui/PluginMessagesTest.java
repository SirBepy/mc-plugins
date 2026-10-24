package dev.sirbepy.mc.core.gui;

import org.bukkit.plugin.messaging.Messenger;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginMessagesTest {

    private final Logger log = Logger.getLogger("PluginMessagesTest");
    private final List<String> warnings = new ArrayList<>();

    PluginMessagesTest() {
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    @Test
    void aPayloadExactlyAtThePaperLimitFitsAndLogsNothing() {
        assertTrue(PluginMessages.fits(log, "x:ui", new byte[Messenger.MAX_MESSAGE_SIZE], Messenger.MAX_MESSAGE_SIZE));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void onePastThePaperLimitDoesNotFitAndTheWarningNamesTheChannelAndSize() {
        assertFalse(PluginMessages.fits(log, "x:ui", new byte[Messenger.MAX_MESSAGE_SIZE + 1], Messenger.MAX_MESSAGE_SIZE));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("x:ui"));
        assertTrue(warnings.get(0).contains(String.valueOf(Messenger.MAX_MESSAGE_SIZE + 1)));
    }

    @Test
    void sendHandsOverTheUtf8BytesOnlyWhenTheyFit() {
        List<byte[]> sent = new ArrayList<>();

        assertTrue(PluginMessages.send(log, "x:ui", "{\"a\":\"é\"}", 10, sent::add));
        assertFalse(PluginMessages.send(log, "x:ui", "{\"a\":\"éé\"}", 10, sent::add), "12 UTF-8 bytes for 10 characters");

        assertEquals(1, sent.size());
        assertEquals("{\"a\":\"é\"}", new String(sent.get(0), java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(1, warnings.size());
    }

    @Test
    void anExplicitLimitIsInclusive() {
        assertTrue(PluginMessages.fits(log, "x:ui", new byte[10], 10));
        assertFalse(PluginMessages.fits(log, "x:ui", new byte[11], 10));
    }
}
