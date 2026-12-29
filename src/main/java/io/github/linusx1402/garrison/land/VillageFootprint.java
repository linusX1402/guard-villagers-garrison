package io.github.linusx1402.garrison.land;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Pure: turns the boxes of a village's structure pieces (or its POIs) into the chunks it claims. */
public final class VillageFootprint {
    /** A structure piece's bounding box in block coordinates, inclusive. */
    public record PieceBox(int minX, int minZ, int maxX, int maxZ) {}

    private VillageFootprint() {}

    /**
     * Chunks touched by the boxes, holes filled, gaps bridged (anchor: the member nearest the chunk of the mean
     * of the box centres), then one chunk of padding on every side. Empty input gives an empty set.
     */
    public static Set<ChunkPos> claim(Collection<PieceBox> pieces) {
        if (pieces.isEmpty()) return new HashSet<>();
        Set<ChunkPos> touched = new HashSet<>();
        double sumX = 0, sumZ = 0;
        for (PieceBox b : pieces) {
            for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) {
                for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) {
                    touched.add(new ChunkPos(x, z));
                }
            }
            sumX += ((double) b.minX() + b.maxX()) / 2;
            sumZ += ((double) b.minZ() + b.maxZ()) / 2;
        }
        ChunkPos mean = new ChunkPos((int) Math.floor(sumX / pieces.size()) >> 4, (int) Math.floor(sumZ / pieces.size()) >> 4);
        return finish(touched, mean);
    }

    /** Same from POI block positions (villages without a structure). */
    public static Set<ChunkPos> claimFromPois(Collection<BlockPos> pois) {
        if (pois.isEmpty()) return new HashSet<>();
        Set<ChunkPos> touched = new HashSet<>();
        double sumX = 0, sumZ = 0;
        for (BlockPos p : pois) {
            touched.add(LandGeometry.of(p));
            sumX += p.getX();
            sumZ += p.getZ();
        }
        ChunkPos mean = new ChunkPos((int) Math.floor(sumX / pois.size()) >> 4, (int) Math.floor(sumZ / pois.size()) >> 4);
        return finish(touched, mean);
    }

    private static Set<ChunkPos> finish(Set<ChunkPos> touched, ChunkPos mean) {
        Set<ChunkPos> filled = LandGeometry.fillHoles(touched);
        ChunkPos anchor = nearest(filled, mean);
        return LandGeometry.dilate(LandGeometry.bridge(filled, anchor, c -> false));
    }

    private static ChunkPos nearest(Set<ChunkPos> chunks, ChunkPos to) {
        ChunkPos best = null;
        long bestD = Long.MAX_VALUE;
        for (ChunkPos c : chunks) {
            long dx = c.x() - to.x(), dz = c.z() - to.z();
            long d = dx * dx + dz * dz;
            boolean better = d < bestD
                    || (d == bestD && (c.x() < best.x() || (c.x() == best.x() && c.z() < best.z())));
            if (better) {
                best = c;
                bestD = d;
            }
        }
        return best;
    }
}
