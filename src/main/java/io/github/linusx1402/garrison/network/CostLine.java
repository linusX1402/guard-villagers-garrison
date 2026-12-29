package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/** One line of an upgrade cost: an item or an item tag, how many it asks and how many the viewer holds (never more than {@code count}). */
public record CostLine(Identifier id, boolean tag, int count, int have) {
    public static final StreamCodec<ByteBuf, CostLine> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, CostLine::id,
            ByteBufCodecs.BOOL, CostLine::tag,
            ByteBufCodecs.VAR_INT, CostLine::count,
            ByteBufCodecs.VAR_INT, CostLine::have,
            CostLine::new);
}
