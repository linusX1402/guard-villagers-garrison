package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.ChunkPos;

/**
 * Another settlement's claimed chunks: its name and packed chunks (at most {@link Limits#LAND_CHUNKS_MAX}). On the wire the
 * first chunk is sent whole and the others as small zigzag offsets from it, so far claims with hundreds of chunks stay a
 * few bytes each ({@link Limits#LAND_NEIGHBOUR_CHUNKS} chunks in all are far below the 1 MiB payload limit).
 */
public record NeighbourLand(String name, List<Long> chunks) {
    public NeighbourLand {
        chunks = List.copyOf(chunks);
    }

    private static int zigzag(int v) {
        return (v << 1) ^ (v >> 31);
    }

    private static int unzigzag(int v) {
        return (v >>> 1) ^ -(v & 1);
    }

    /** Count, then the base chunk (x, z zigzag) and the offsets of every further chunk from the base. */
    static void writeChunks(ByteBuf buf, List<Long> chunks) {
        if (chunks.size() > Limits.LAND_CHUNKS_MAX) throw new EncoderException("too many chunks: " + chunks.size());
        VarInt.write(buf, chunks.size());
        if (chunks.isEmpty()) return;
        ChunkPos base = ChunkPos.unpack(chunks.get(0));
        VarInt.write(buf, zigzag(base.x()));
        VarInt.write(buf, zigzag(base.z()));
        for (int i = 1; i < chunks.size(); i++) {
            ChunkPos c = ChunkPos.unpack(chunks.get(i));
            VarInt.write(buf, zigzag(c.x() - base.x()));
            VarInt.write(buf, zigzag(c.z() - base.z()));
        }
    }

    static List<Long> readChunks(ByteBuf buf) {
        int n = VarInt.read(buf);
        if (n < 0 || n > Limits.LAND_CHUNKS_MAX) throw new DecoderException("too many chunks: " + n);
        List<Long> out = new ArrayList<>(n);
        if (n == 0) return out;
        int bx = unzigzag(VarInt.read(buf));
        int bz = unzigzag(VarInt.read(buf));
        out.add(ChunkPos.pack(bx, bz));
        for (int i = 1; i < n; i++) {
            out.add(ChunkPos.pack(bx + unzigzag(VarInt.read(buf)), bz + unzigzag(VarInt.read(buf))));
        }
        return out;
    }

    private static final StreamCodec<ByteBuf, List<Long>> CHUNKS = StreamCodec.of(NeighbourLand::writeChunks, NeighbourLand::readChunks);

    public static final StreamCodec<ByteBuf, NeighbourLand> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), NeighbourLand::name,
            CHUNKS, NeighbourLand::chunks,
            NeighbourLand::new);
}
