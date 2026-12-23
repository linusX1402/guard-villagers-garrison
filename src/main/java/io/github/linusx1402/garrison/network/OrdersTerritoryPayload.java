package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Territory;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, to ranked players holding an orders scroll: the active territory and the territories of its settlement (the active
 * one included) for drawing. Empty means "nothing to draw": no orders, no rank, no active territory here.
 */
public record OrdersTerritoryPayload(Optional<UUID> active, List<Territory> territories, Optional<OrdersFrame> frame)
        implements CustomPacketPayload {
    public static final OrdersTerritoryPayload EMPTY = new OrdersTerritoryPayload(Optional.empty(), List.of(), Optional.empty());

    public static final Type<OrdersTerritoryPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_territory"));
    public static final StreamCodec<ByteBuf, OrdersTerritoryPayload> STREAM_CODEC = StreamCodec.composite(
            ActionCodecs.OPTIONAL_UUID, OrdersTerritoryPayload::active,
            Territory.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.TERRITORIES_PER_SETTLEMENT)), OrdersTerritoryPayload::territories,
            ByteBufCodecs.optional(OrdersFrame.STREAM_CODEC), OrdersTerritoryPayload::frame,
            OrdersTerritoryPayload::new);

    public OrdersTerritoryPayload(Optional<UUID> active, List<Territory> territories) {
        this(active, territories, Optional.empty());
    }

    public OrdersTerritoryPayload {
        territories = List.copyOf(territories);
    }

    public boolean isEmpty() {
        return active.isEmpty() && territories.isEmpty();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
