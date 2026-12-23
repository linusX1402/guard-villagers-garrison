package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: an edit of {@code territoryId}; the sender must hold an orders scroll. */
public record OrdersActionPayload(UUID territoryId, OrdersAction action) implements CustomPacketPayload {
    public static final Type<OrdersActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_action"));
    public static final StreamCodec<ByteBuf, OrdersActionPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, OrdersActionPayload::territoryId,
            OrdersAction.STREAM_CODEC, OrdersActionPayload::action,
            OrdersActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
