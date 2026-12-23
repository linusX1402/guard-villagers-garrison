package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The settlement frame of the territories sent for the orders scroll preview: its centre and shape reach, so the client
 * can show a too-far shape in red before the server refuses it.
 */
public record OrdersFrame(BlockPos centre, int shapeReach) {
    public static final StreamCodec<ByteBuf, OrdersFrame> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OrdersFrame::centre,
            ByteBufCodecs.VAR_INT, OrdersFrame::shapeReach,
            OrdersFrame::new);
}
