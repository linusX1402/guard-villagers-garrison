package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the outcome of the last action. {@code message} is empty on success and a translatable reason on refusal. */
public record ActionResultPayload(boolean success, Component message) implements CustomPacketPayload {
    public static final Type<ActionResultPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "action_result"));
    public static final StreamCodec<ByteBuf, ActionResultPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ActionResultPayload::success,
            ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, ActionResultPayload::message,
            ActionResultPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
