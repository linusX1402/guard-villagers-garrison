package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C: the settlement of the board at {@code board} was dissolved. The client closes that board's screen; the reason
 * goes to the action bar as a separate system message. Nothing is stored: the next use of the board runs the resolver.
 */
public record BoardClosedPayload(BlockPos board) implements CustomPacketPayload {
    public static final Type<BoardClosedPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_closed"));
    public static final StreamCodec<ByteBuf, BoardClosedPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardClosedPayload::board, BoardClosedPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
