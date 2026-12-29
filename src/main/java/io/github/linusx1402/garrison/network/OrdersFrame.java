package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.ChunkPos;

/**
 * The settlement frame of the territories sent for the orders scroll preview: its centre, its claimed chunks (packed
 * {@code ChunkPos}, order irrelevant, at most {@link Limits#LAND_CHUNKS_MAX}) and its name, so the client can show a shape
 * outside the claim in red before the server refuses it. A settlement without land sends an empty list.
 */
public record OrdersFrame(BlockPos centre, List<Long> chunks, String name) {
    public OrdersFrame {
        chunks = List.copyOf(chunks);
    }

    public static final StreamCodec<ByteBuf, OrdersFrame> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OrdersFrame::centre,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(Limits.LAND_CHUNKS_MAX)), OrdersFrame::chunks,
            ByteBufCodecs.STRING_UTF8, OrdersFrame::name,
            OrdersFrame::new);

    /**
     * The frame of a settlement. A claim over {@link Limits#LAND_CHUNKS_MAX} chunks (converted and generated villages keep
     * all their chunks even over the level limit) would make the codec throw and disconnect the player, so only the chunks
     * nearest to the centre chunk are sent; the client then shows the rest as outside, and the server still checks every
     * shape against the whole claim.
     */
    public static OrdersFrame of(BlockPos centre, Set<ChunkPos> claimed, String name) {
        return new OrdersFrame(centre, bounded(centre, claimed), name);
    }

    static List<Long> bounded(BlockPos centre, Set<ChunkPos> claimed) {
        if (claimed.size() <= Limits.LAND_CHUNKS_MAX) return claimed.stream().map(ChunkPos::pack).toList();
        int cx = centre.getX() >> 4;
        int cz = centre.getZ() >> 4;
        return claimed.stream()
                .sorted(Comparator.comparingLong((ChunkPos c) -> {
                    long dx = c.x() - cx;
                    long dz = c.z() - cz;
                    return dx * dx + dz * dz;
                }).thenComparingLong(ChunkPos::pack))
                .limit(Limits.LAND_CHUNKS_MAX).map(ChunkPos::pack).toList();
    }
}
