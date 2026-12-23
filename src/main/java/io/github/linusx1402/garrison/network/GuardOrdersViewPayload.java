package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the orders view of one guard. {@code open} is true after sneak + right-click, false for an update. */
public record GuardOrdersViewPayload(GuardOrdersSnapshot snapshot, boolean open) implements CustomPacketPayload {
    public static final Type<GuardOrdersViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_orders_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardOrdersViewPayload> STREAM_CODEC = StreamCodec.composite(
            GuardOrdersSnapshot.STREAM_CODEC, GuardOrdersViewPayload::snapshot,
            ByteBufCodecs.BOOL, GuardOrdersViewPayload::open,
            GuardOrdersViewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
