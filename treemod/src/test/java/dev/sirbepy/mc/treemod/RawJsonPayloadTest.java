package dev.sirbepy.mc.treemod;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The codec every channel's payload shares: raw UTF-8 JSON, the bytes the Paper side sends and reads. */
class RawJsonPayloadTest {

    /** A stand-in channel record; the real ones only add their own channel id. */
    record Probe(String json) implements RawJsonPayload {
        @Override
        public Type<Probe> type() {
            return null;
        }
    }

    private final StreamCodec<ByteBuf, Probe> codec = RawJsonPayload.codec(Probe::new);

    @Test
    void writesTheJsonAsBareUtf8WithNoLengthPrefix() {
        ByteBuf buf = Unpooled.buffer();

        codec.encode(buf, new Probe("{\"name\":\"Žana\"}"));

        byte[] written = new byte[buf.readableBytes()];
        buf.readBytes(written);
        assertArrayEquals("{\"name\":\"Žana\"}".getBytes(StandardCharsets.UTF_8), written);
    }

    /** The wide board's snapshot crosses the wire as these bytes: encoded, decoded and parsed it must come out whole. */
    @Test
    void aBoardSnapshotSurvivesTheCodecAndParsesBack() {
        ByteBuf buf = Unpooled.buffer();
        codec.encode(buf, new Probe(GuildDataTest.BOARD_SNAPSHOT));

        Probe back = codec.decode(buf);

        GuildData data = GuildDataTest.parse(back.json());
        assertEquals("Žana", data.board().name());
        assertEquals(GuildDataTest.parse(GuildDataTest.BOARD_SNAPSHOT), data, "nothing is lost or reordered on the wire");
    }

    @Test
    void readsTheWholeBufferBackAsOnePayload() {
        ByteBuf buf = Unpooled.wrappedBuffer("{\"type\":\"almanac\",\"v\":1}".getBytes(StandardCharsets.UTF_8));

        assertEquals("{\"type\":\"almanac\",\"v\":1}", codec.decode(buf).json());
        assertEquals(0, buf.readableBytes(), "nothing is left for a following read");
    }
}
