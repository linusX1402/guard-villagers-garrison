package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The guards assigned to one shape, loaded or not. Only shapes with at least one guard are listed.
 *
 * @param shape  a post id, a route id, the territory id for the guards of its areas, or the camp id for the guards of the
 *               camp area
 * @param count  how many guards; more than 1 at a post only in older worlds
 * @param holder the shown name of one of them with its number ("Ulf #2"): at a post the guard that holds it
 */
public record Assigned(UUID shape, int count, String holder) {
    public Assigned {
        if (holder.length() > NetLimits.LABEL) holder = holder.substring(0, NetLimits.LABEL);
    }

    public static final StreamCodec<ByteBuf, Assigned> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Assigned::shape,
            ByteBufCodecs.VAR_INT, Assigned::count,
            ByteBufCodecs.stringUtf8(NetLimits.LABEL), Assigned::holder,
            Assigned::new);

    public static Optional<Assigned> at(List<Assigned> list, UUID shape) {
        for (Assigned a : list) if (a.shape().equals(shape)) return Optional.of(a);
        return Optional.empty();
    }
}
