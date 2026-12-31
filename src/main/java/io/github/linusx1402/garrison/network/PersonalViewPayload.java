package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the viewer's own guards for the Personal Guards screen. Never carries anyone else's guards. */
public record PersonalViewPayload(PersonalView view) implements CustomPacketPayload {
    public static final Type<PersonalViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "personal_view"));
    public static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, PersonalViewPayload> STREAM_CODEC = StreamCodec.composite(
            PersonalView.STREAM_CODEC, PersonalViewPayload::view, PersonalViewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
