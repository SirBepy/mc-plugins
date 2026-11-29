package dev.sirbepy.mc.treemod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * The {@code tweaks:pack} hello (client to server): which modpack this jar was built into, so the
 * Tweaks plugin can tell a player on an old pack to update. Raw JSON like {@link GuildPayload}.
 */
public record PackPayload(String json) implements RawJsonPayload {

    public static final Type<PackPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("tweaks", "pack"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PackPayload> CODEC = RawJsonPayload.codec(PackPayload::new);

    @Override
    public Type<PackPayload> type() {
        return TYPE;
    }
}
