package dev.sirbepy.mc.treemod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * One {@code haru:quest} message, either direction: a UTF-8 JSON object filling the whole payload with
 * no length prefix, same shape as {@link TreePayload} for {@code classes:tree} (QuestChannel in the
 * Haru plugin sends and reads raw plugin-message bytes on the Paper side).
 */
public record QuestPayload(String json) implements RawJsonPayload {

    public static final Type<QuestPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("haru", "quest"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuestPayload> CODEC = RawJsonPayload.codec(QuestPayload::new);

    @Override
    public Type<QuestPayload> type() {
        return TYPE;
    }
}
