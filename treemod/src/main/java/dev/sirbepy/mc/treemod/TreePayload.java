package dev.sirbepy.mc.treemod;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * One {@code classes:tree} message, either direction: a UTF-8 JSON object filling the whole payload
 * with no length prefix, because the Paper side (TreeChannel in the Classes plugin) sends and reads
 * raw plugin-message bytes.
 */
public record TreePayload(String json) implements RawJsonPayload {

    public static final Type<TreePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("classes", "tree"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TreePayload> CODEC = RawJsonPayload.codec(TreePayload::new);

    @Override
    public Type<TreePayload> type() {
        return TYPE;
    }
}
