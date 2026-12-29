package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The settlement's land as the board's Land page draws it. Chunks are packed {@code ChunkPos} longs ({@code ChunkPos.pack});
 * every list is bounded and cut on the server, see {@link LandSnapshots}. Players who may only view get the same data.
 *
 * @param level         the settlement's level (OUTPOST when it has no land)
 * @param maxChunks     chunk limit of {@code level}
 * @param maxGuards     guard limit of {@code level}
 * @param deskChunk     the chunk of the desk the viewer stands at
 * @param chunks        claimed chunks, at most {@link Limits#LAND_CHUNKS_MAX} (the nearest to the centre when over)
 * @param pending       the village footprint has not been applied yet
 * @param neighbours    other settlements' chunks near this land, at most {@link Limits#LAND_NEIGHBOUR_CHUNKS} chunks in all
 * @param upgrade       the next level; empty at Castle or when no cost is configured
 * @param blockedChunks own chunks that cannot be released: centre, desks, shapes, assigned guard spots
 */
public record LandInfo(SettlementLevel level, int maxChunks, int maxGuards, long deskChunk, List<Long> chunks, boolean pending,
                       List<NeighbourLand> neighbours, Optional<UpgradeInfo> upgrade, List<Long> blockedChunks) {
    /** Nothing known or no land. */
    public static final LandInfo NONE = new LandInfo(SettlementLevel.OUTPOST, 0, 0, 0L, List.of(), false, List.of(), Optional.empty(), List.of());

    public LandInfo {
        chunks = List.copyOf(chunks);
        neighbours = List.copyOf(neighbours);
        blockedChunks = List.copyOf(blockedChunks);
    }

    static final StreamCodec<ByteBuf, List<Long>> CHUNK_LIST = ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(Limits.LAND_CHUNKS_MAX));

    public static final StreamCodec<ByteBuf, LandInfo> STREAM_CODEC = StreamCodec.composite(
            SettlementLevel.STREAM_CODEC, LandInfo::level,
            ByteBufCodecs.VAR_INT, LandInfo::maxChunks,
            ByteBufCodecs.VAR_INT, LandInfo::maxGuards,
            ByteBufCodecs.VAR_LONG, LandInfo::deskChunk,
            CHUNK_LIST, LandInfo::chunks,
            ByteBufCodecs.BOOL, LandInfo::pending,
            NeighbourLand.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.LAND_NEIGHBOURS)), LandInfo::neighbours,
            ByteBufCodecs.optional(UpgradeInfo.STREAM_CODEC), LandInfo::upgrade,
            CHUNK_LIST, LandInfo::blockedChunks,
            LandInfo::new);
}
