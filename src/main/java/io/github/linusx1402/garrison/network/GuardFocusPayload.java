package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: the guard (entity UUID) the sender selects with the orders scroll in their hand; empty deselects. */
public record GuardFocusPayload(Optional<UUID> guard) implements CustomPacketPayload {
    public static final Type<GuardFocusPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_focus"));
    public static final StreamCodec<ByteBuf, GuardFocusPayload> STREAM_CODEC = StreamCodec.composite(
            ActionCodecs.OPTIONAL_UUID, GuardFocusPayload::guard, GuardFocusPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
