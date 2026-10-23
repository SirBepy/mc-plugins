package dev.sirbepy.mc.treemod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

/**
 * One {@code almanac:ui} message, server to client: a UTF-8 JSON object filling the whole payload with
 * no length prefix, the same shape as {@link GuildPayload}, because the Paper side (AlmanacChannel in
 * the Almanac plugin) sends raw plugin-message bytes.
 */
public record AlmanacPayload(String json) implements CustomPacketPayload {

    public static final Type<AlmanacPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("almanac", "ui"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AlmanacPayload> CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeBytes(payload.json().getBytes(StandardCharsets.UTF_8)),
            buf -> {
                byte[] bytes = new byte[buf.readableBytes()];
                buf.readBytes(bytes);
                return new AlmanacPayload(new String(bytes, StandardCharsets.UTF_8));
            });

    @Override
    public Type<AlmanacPayload> type() {
        return TYPE;
    }
}
