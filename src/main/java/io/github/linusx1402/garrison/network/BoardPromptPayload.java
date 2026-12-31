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
 * S2C: the board at {@code board} is not bound yet. With a {@code candidate} it stands in the padding of that settlement and the client
 * offers only joining it. Without one it stands on free land and the client asks for a name to found a new settlement.
 *
 * @param candidateName the candidate's shown name (at most {@link ActionCodecs#NAME} long; empty without a candidate)
 * @param found whether this player may found now (rank, limit)
 * @param limit the owned-settlement limit, shown with {@code LIMIT}
 */
public record BoardPromptPayload(BlockPos board, Optional<UUID> candidate, String candidateName,
                                 FoundState found, int limit) implements CustomPacketPayload {
    public static final Type<BoardPromptPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "board_prompt"));
    public static final StreamCodec<ByteBuf, BoardPromptPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BoardPromptPayload::board,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), BoardPromptPayload::candidate,
            ActionCodecs.NAME, BoardPromptPayload::candidateName,
            ByteBufCodecs.idMapper(i -> FoundState.values()[Math.floorMod(i, FoundState.values().length)], FoundState::ordinal),
            BoardPromptPayload::found,
            ByteBufCodecs.VAR_INT, BoardPromptPayload::limit,
            BoardPromptPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
