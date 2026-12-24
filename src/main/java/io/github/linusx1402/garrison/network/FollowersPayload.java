package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the entity ids of the loaded guards that follow the receiver in their level now, ascending. Sent on change only. */
public record FollowersPayload(List<Integer> guards) implements CustomPacketPayload {
    public static final Type<FollowersPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "followers"));
    public static final StreamCodec<ByteBuf, FollowersPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(NetLimits.FOLLOWERS)), FollowersPayload::guards, FollowersPayload::new);

    public FollowersPayload {
        guards = List.copyOf(guards.size() > NetLimits.FOLLOWERS ? guards.subList(0, NetLimits.FOLLOWERS) : guards);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
