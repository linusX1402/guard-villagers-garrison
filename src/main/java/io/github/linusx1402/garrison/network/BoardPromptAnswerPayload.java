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
 * C2S: the answer to a {@link BoardPromptPayload}. {@code join} true binds the board to {@code candidate}; false founds
 * a new BOARD settlement at the board. The server checks that the question still stands and has this candidate.
 */
public record BoardPromptAnswerPayload(BlockPos board, UUID candidate, boolean join) implements CustomPacketPayload {
    public static final Type<BoardPromptAnswerPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_prompt_answer"));
    public static final StreamCodec<ByteBuf, BoardPromptAnswerPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardPromptAnswerPayload::board,
            UUIDUtil.STREAM_CODEC, BoardPromptAnswerPayload::candidate,
            ByteBufCodecs.BOOL, BoardPromptAnswerPayload::join,
            BoardPromptAnswerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
