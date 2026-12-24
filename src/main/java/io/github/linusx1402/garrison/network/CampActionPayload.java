package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: a change to the sender's own camp. */
public record CampActionPayload(CampAction action) implements CustomPacketPayload {
    public static final Type<CampActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "camp_action"));
    public static final StreamCodec<ByteBuf, CampActionPayload> STREAM_CODEC = StreamCodec.composite(
            CampAction.STREAM_CODEC, CampActionPayload::action, CampActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
