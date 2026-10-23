package dev.sirbepy.mc.treemod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * One {@code guild:ui} message, either direction: a UTF-8 JSON object filling the whole payload with
 * no length prefix, the same shape as {@link TreePayload}, because the Paper side (GuildChannel in the
 * Guild plugin) sends and reads raw plugin-message bytes.
 */
public record GuildPayload(String json) implements RawJsonPayload {

    public static final Type<GuildPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("guild", "ui"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GuildPayload> CODEC = RawJsonPayload.codec(GuildPayload::new);

    @Override
    public Type<GuildPayload> type() {
        return TYPE;
    }
}
