package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.FoundState;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C: the board at {@code board} stands outside every settlement. The client asks for a name to found a new settlement
 * here and, when {@code candidate} is present (a settlement within twice the settlement radius), offers to join it instead.
 *
 * @param candidateName the candidate's shown name (at most {@link ActionCodecs#NAME} long; empty without a candidate)
 * @param distance horizontal blocks from the candidate's centre to the board
 * @param found whether this player may found now (rank, limit)
 * @param limit the owned-settlement limit, shown with {@code LIMIT}
 */
public record BoardPromptPayload(BlockPos board, Optional<UUID> candidate, String candidateName, int distance,
                                 FoundState found, int limit) implements CustomPacketPayload {
    public static final Type<BoardPromptPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_prompt"));
    public static final StreamCodec<ByteBuf, BoardPromptPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardPromptPayload::board,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), BoardPromptPayload::candidate,
            ActionCodecs.NAME, BoardPromptPayload::candidateName,
            ByteBufCodecs.VAR_INT, BoardPromptPayload::distance,
            ByteBufCodecs.idMapper(i -> FoundState.values()[Math.floorMod(i, FoundState.values().length)], FoundState::ordinal),
            BoardPromptPayload::found,
            ByteBufCodecs.VAR_INT, BoardPromptPayload::limit,
            BoardPromptPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
