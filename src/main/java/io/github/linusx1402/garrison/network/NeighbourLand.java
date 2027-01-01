package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Another settlement's chunks near the viewed land: its name and packed chunks (at most {@link Limits#LAND_NEIGHBOUR_CHUNKS}). */
public record NeighbourLand(String name, List<Long> chunks) {
    public NeighbourLand {
        chunks = List.copyOf(chunks);
    }

    public static final StreamCodec<ByteBuf, NeighbourLand> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), NeighbourLand::name,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(Limits.LAND_NEIGHBOUR_CHUNKS)), NeighbourLand::chunks,
            NeighbourLand::new);
}
