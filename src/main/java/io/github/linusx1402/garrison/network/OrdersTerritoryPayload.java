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
 * S2C, to players holding an orders scroll: the active territory and the territories of its settlement (the active
 * one included) for drawing (ranked players only), and the holder's own camp ({@link CampInfo}, no rank needed). Empty
 * means "nothing to draw": no orders, no rank and no camp, no active territory here. {@code assigned}: the guards per
 * post and route of all these territories and of the camp, those of areas under the territory id or the camp id.
 */
public record OrdersTerritoryPayload(Optional<UUID> active, List<Territory> territories, Optional<OrdersFrame> frame, CampInfo camp,
                                     List<Assigned> assigned) implements CustomPacketPayload {
    public static final OrdersTerritoryPayload EMPTY = new OrdersTerritoryPayload(Optional.empty(), List.of(), Optional.empty(), CampInfo.NONE);

    public static final Type<OrdersTerritoryPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_territory"));
    public static final StreamCodec<ByteBuf, OrdersTerritoryPayload> STREAM_CODEC = StreamCodec.composite(
            ActionCodecs.OPTIONAL_UUID, OrdersTerritoryPayload::active,
            Territory.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.TERRITORIES_PER_SETTLEMENT)), OrdersTerritoryPayload::territories,
            ByteBufCodecs.optional(OrdersFrame.STREAM_CODEC), OrdersTerritoryPayload::frame,
            CampInfo.STREAM_CODEC, OrdersTerritoryPayload::camp,
            Assigned.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.ASSIGNED_SHAPES)), OrdersTerritoryPayload::assigned,
            OrdersTerritoryPayload::new);

    public OrdersTerritoryPayload(Optional<UUID> active, List<Territory> territories) {
        this(active, territories, Optional.empty());
    }

    public OrdersTerritoryPayload(Optional<UUID> active, List<Territory> territories, Optional<OrdersFrame> frame) {
        this(active, territories, frame, CampInfo.NONE);
    }

    public OrdersTerritoryPayload(Optional<UUID> active, List<Territory> territories, Optional<OrdersFrame> frame, CampInfo camp) {
        this(active, territories, frame, camp, List.of());
    }

    public OrdersTerritoryPayload {
        territories = List.copyOf(territories);
        assigned = List.copyOf(assigned.size() > NetLimits.ASSIGNED_SHAPES ? assigned.subList(0, NetLimits.ASSIGNED_SHAPES) : assigned);
    }

    /** The guards at a post, on a route, or (territory id, camp id) in the areas; empty when there are none. */
    public Optional<Assigned> assignedAt(UUID shape) {
        return Assigned.at(assigned, shape);
    }

    /** Only the camp part, for a holder whose scroll draws no territory. */
    public static OrdersTerritoryPayload campOnly(CampInfo camp) {
        return campOnly(camp, List.of());
    }

    public static OrdersTerritoryPayload campOnly(CampInfo camp, List<Assigned> assigned) {
        return new OrdersTerritoryPayload(Optional.empty(), List.of(), Optional.empty(), camp, assigned);
    }

    public OrdersTerritoryPayload withCamp(CampInfo camp) {
        return new OrdersTerritoryPayload(active, territories, frame, camp, assigned);
    }

    public boolean isEmpty() {
        return active.isEmpty() && territories.isEmpty() && camp.camp().isEmpty();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
