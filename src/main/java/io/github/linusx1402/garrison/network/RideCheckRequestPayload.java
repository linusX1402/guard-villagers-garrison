package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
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
 * C2S: "check for riders" on a territory (or the sender's own camp: {@code territory} is then the sender's UUID). With
 * {@code boardPos} the territory must belong to that board's settlement; without it the sender must hold an orders scroll.
 * {@code shape} is an area, route or post of it; without one the territory's areas are checked.
 */
public record RideCheckRequestPayload(UUID territory, Optional<UUID> shape, Optional<BlockPos> boardPos) implements CustomPacketPayload {
    public static final Type<RideCheckRequestPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "ride_check_request"));
    public static final StreamCodec<ByteBuf, RideCheckRequestPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RideCheckRequestPayload::territory,
            UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs::optional), RideCheckRequestPayload::shape,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs::optional), RideCheckRequestPayload::boardPos,
            RideCheckRequestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
