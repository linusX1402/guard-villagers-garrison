package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.naming.GuardGender;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The second guard on a camel, as much as the preview and the list need. {@code name} is the custom name, empty for the
 * default name.
 */
public record RidePartner(int entityId, String name, GuardGender gender, GuardVitals vitals, GuardEquipment equipment) {
    public RidePartner {
        if (name == null) name = "";
        if (name.length() > NetLimits.TEXT) name = name.substring(0, NetLimits.TEXT);
        if (gender == null) gender = GuardGender.NEUTRAL;
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, RidePartner> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RidePartner::entityId,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), RidePartner::name,
            GuardGender.STREAM_CODEC, RidePartner::gender,
            GuardVitals.STREAM_CODEC, RidePartner::vitals,
            GuardEquipment.STREAM_CODEC, RidePartner::equipment,
            RidePartner::new);
}
