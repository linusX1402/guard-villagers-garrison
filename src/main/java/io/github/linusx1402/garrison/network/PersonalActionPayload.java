package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: an action of the Personal Guards screen. */
public record PersonalActionPayload(PersonalAction action) implements CustomPacketPayload {
    public static final Type<PersonalActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "personal_action"));
    public static final StreamCodec<ByteBuf, PersonalActionPayload> STREAM_CODEC = StreamCodec.composite(
            PersonalAction.STREAM_CODEC, PersonalActionPayload::action, PersonalActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
