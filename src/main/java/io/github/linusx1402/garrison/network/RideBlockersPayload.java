package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.RideCheck;
import io.github.linusx1402.garrison.rules.Rideable;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, only ever to the player who gave or asked for the order: the cells that keep a horse from a duty (spec section 6).
 * {@code territory} is the territory id, or the camp owner's id for a camp; {@code shape} is the area, route or post id, or
 * {@link #WHOLE} for a request without a shape, which checks the territory's areas only. An empty {@code cells} list means
 * "nothing blocks this any more": the client drops an old highlight of that shape. At most {@link RideCheck#MAX_BLOCKERS} cells.
 */
public record RideBlockersPayload(UUID territory, UUID shape, List<BlockerCell> cells) implements CustomPacketPayload {
    public static final Type<RideBlockersPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "ride_blockers"));
    /** The shape id of a request for the whole territory. */
    public static final UUID WHOLE = new UUID(0L, 0L);

    /** One blocking cell and why. */
    public record BlockerCell(BlockPos pos, Rideable.Reason reason) {
        static final StreamCodec<ByteBuf, Rideable.Reason> REASON_CODEC = ByteBufCodecs.VAR_INT.map(i -> {
            Rideable.Reason[] all = Rideable.Reason.values();
            if (i < 0 || i >= all.length) throw new io.netty.handler.codec.DecoderException("Unknown ride blocker reason " + i);
            return all[i];
        }, Rideable.Reason::ordinal);
        public static final StreamCodec<ByteBuf, BlockerCell> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, BlockerCell::pos,
                REASON_CODEC, BlockerCell::reason,
                BlockerCell::new);
    }

    public static final StreamCodec<ByteBuf, RideBlockersPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RideBlockersPayload::territory,
            UUIDUtil.STREAM_CODEC, RideBlockersPayload::shape,
            BlockerCell.STREAM_CODEC.apply(ByteBufCodecs.list(RideCheck.MAX_BLOCKERS)), RideBlockersPayload::cells,
            RideBlockersPayload::new);

    public RideBlockersPayload {
        cells = List.copyOf(cells.size() > RideCheck.MAX_BLOCKERS ? cells.subList(0, RideCheck.MAX_BLOCKERS) : cells);
    }

    /** The payload for a check result's blockers. */
    public static RideBlockersPayload of(UUID territory, UUID shape, List<RideCheck.Blocker> blockers) {
        return new RideBlockersPayload(territory, shape,
                blockers.stream().limit(RideCheck.MAX_BLOCKERS).map(b -> new BlockerCell(b.pos().immutable(), b.reason())).toList());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
