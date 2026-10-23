package dev.sirbepy.mc.treemod;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.nio.charset.StandardCharsets;
import java.util.function.Function;

/**
 * A payload that is one UTF-8 JSON object filling the whole plugin message, with no length prefix:
 * the shape every Paper-side channel (TreeChannel, GuildChannel, QuestChannel, AlmanacChannel) sends
 * and reads as raw bytes. Fabric needs a distinct payload type per channel, so each channel keeps its
 * own record and only the codec is shared.
 */
public interface RawJsonPayload extends CustomPacketPayload {

    String json();

    /** The codec for a raw-JSON payload; {@code make} wraps the decoded text in the channel's own record. */
    static <B extends ByteBuf, T extends RawJsonPayload> StreamCodec<B, T> codec(Function<String, T> make) {
        return StreamCodec.of(
                (buf, payload) -> buf.writeBytes(payload.json().getBytes(StandardCharsets.UTF_8)),
                buf -> {
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return make.apply(new String(bytes, StandardCharsets.UTF_8));
                });
    }
}
