package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: an order for the guard with {@code entityId}. Without {@code boardPos} the guard must be within
 * {@link NetLimits#GUARD_REACH} blocks of the player; with it, the guard must be listed on that board.
 */
public record GuardActionPayload(int entityId, Optional<BlockPos> boardPos, GuardAction action) implements CustomPacketPayload {
    public static final Type<GuardActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_action"));
    public static final StreamCodec<ByteBuf, GuardActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GuardActionPayload::entityId,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs::optional), GuardActionPayload::boardPos,
            GuardAction.STREAM_CODEC, GuardActionPayload::action,
            GuardActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
