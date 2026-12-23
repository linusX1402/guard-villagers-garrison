package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the board snapshot. {@code open} is true when the player just used the board, false for an update. */
public record BoardViewPayload(BlockPos boardPos, BoardSnapshot snapshot, boolean open) implements CustomPacketPayload {
    public static final Type<BoardViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BoardViewPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardViewPayload::boardPos,
            BoardSnapshot.STREAM_CODEC, BoardViewPayload::snapshot,
            ByteBufCodecs.BOOL, BoardViewPayload::open,
            BoardViewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
