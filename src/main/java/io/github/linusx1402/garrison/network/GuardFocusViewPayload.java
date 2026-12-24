package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the selected guard as it is now; empty when the selection ended or was refused. */
public record GuardFocusViewPayload(Optional<GuardFocus> focus) implements CustomPacketPayload {
    public static final GuardFocusViewPayload EMPTY = new GuardFocusViewPayload(Optional.empty());

    public static final Type<GuardFocusViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_focus_view"));
    public static final StreamCodec<ByteBuf, GuardFocusViewPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(GuardFocus.STREAM_CODEC), GuardFocusViewPayload::focus, GuardFocusViewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
