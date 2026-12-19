package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import io.netty.buffer.ByteBuf;

/** C2S: an action at the board at {@code boardPos}. The settlement is derived from that block on the server. */
public record BoardActionPayload(BlockPos boardPos, BoardAction action) implements CustomPacketPayload {
    public static final Type<BoardActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_action"));
    public static final StreamCodec<ByteBuf, BoardActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardActionPayload::boardPos,
            BoardAction.STREAM_CODEC, BoardActionPayload::action,
            BoardActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
