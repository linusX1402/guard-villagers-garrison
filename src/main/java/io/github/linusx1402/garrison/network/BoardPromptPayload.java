package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C: the board at {@code board} stands outside every settlement but within twice the settlement radius of
 * {@code candidate}. The client asks: join that settlement, or found a new one here (spec Phase 2.3).
 *
 * @param candidateName the candidate's shown name (at most {@link ActionCodecs#NAME} long)
 * @param distance horizontal blocks from the candidate's centre to the board
 */
public record BoardPromptPayload(BlockPos board, UUID candidate, String candidateName, int distance) implements CustomPacketPayload {
    public static final Type<BoardPromptPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_prompt"));
    public static final StreamCodec<ByteBuf, BoardPromptPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardPromptPayload::board,
            UUIDUtil.STREAM_CODEC, BoardPromptPayload::candidate,
            ActionCodecs.NAME, BoardPromptPayload::candidateName,
            ByteBufCodecs.VAR_INT, BoardPromptPayload::distance,
            BoardPromptPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
