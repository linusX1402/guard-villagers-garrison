package io.github.linusx1402.garrison.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Where a village's mounted guard is spawned: a level 2 x 2 spot just outside the horse pen. Pure over
 * {@link Rideable.Grid}, with no randomness, so every chunk of a village makes the same choice from the same blocks. Here
 * {@link Rideable.Kind#FLOOR} is solid footing and {@link Rideable.Kind#AIR} is a cell without collision or fluid; any
 * other kind (fence, wall, door, gate...) blocks the spot. Unlike {@link Rideable}, slopes are not accepted: all four
 * columns stand on the same level.
 */
public final class MountedSpawnSpot {
    /** Free blocks above the floor a spawned horse and its seated rider need. */
    public static final int MOUNTED_HEADROOM = 3;

    /**
     * Feet levels tried per column, relative to one above the pen's lowest layer, in this order. Kept small so a roof or a
     * cave next to the pen is not taken for the ground.
     */
    private static final int[] Y_OFFSETS = {0, 1, -1, 2, -2};

    private MountedSpawnSpot() {}

    /**
     * The first valid spot, searched in growing squares around {@code penBox} up to {@code radius} blocks from its edge.
     * The result is the footprint's lowest corner at feet level: it covers x..x+1 and z..z+1, so the horse stands at
     * (x + 1, y, z + 1). A footprint lies fully outside the pen, inside the boxes of the village's open ground (streets
     * and town centres, compared in x and z only) and inside {@code chunkBox}; one that does not is skipped and the search goes on.
     */
    public static Optional<BlockPos> find(BoundingBox penBox, Collection<BoundingBox> villageBoxes, int radius,
            BoundingBox chunkBox, Rideable.Grid grid) {
        return find(penBox, villageBoxes, radius, chunkBox, grid, MOUNTED_HEADROOM);
    }

    /** The same search for a mount that needs {@code headroom} free blocks above the floor. */
    public static Optional<BlockPos> find(BoundingBox penBox, Collection<BoundingBox> villageBoxes, int radius,
            BoundingBox chunkBox, Rideable.Grid grid, int headroom) {
        int baseY = penBox.minY() + 1;
        for (BlockPos corner : footprints(penBox, villageBoxes, radius)) {
            int x = corner.getX();
            int z = corner.getZ();
            if (!inColumn(chunkBox, x, z) || !inColumn(chunkBox, x + 1, z + 1)) continue;
            for (int offset : Y_OFFSETS) {
                if (fits(grid, x, baseY + offset, z, headroom)) return Optional.of(new BlockPos(x, baseY + offset, z));
            }
        }
        return Optional.empty();
    }

    /**
     * The one chunk that searches for a pen's spot: the chunk holding the most possible footprints (outside the pen,
     * within the radius, inside the open-ground boxes, not crossing a chunk edge); ties go to the lowest x, then z. It looks
     * at boxes only, no blocks, so every chunk of the village gets the same answer and a pen gets one guard at most.
     * Empty if there is no footprint at all.
     */
    public static Optional<ChunkPos> ownerChunk(BoundingBox penBox, Collection<BoundingBox> villageBoxes, int radius) {
        Map<ChunkPos, Integer> counts = new HashMap<>();
        for (BlockPos corner : footprints(penBox, villageBoxes, radius)) {
            int chunkX = corner.getX() >> 4;
            int chunkZ = corner.getZ() >> 4;
            if (chunkX != (corner.getX() + 1) >> 4 || chunkZ != (corner.getZ() + 1) >> 4) continue;
            counts.merge(new ChunkPos(chunkX, chunkZ), 1, Integer::sum);
        }
        Comparator<Map.Entry<ChunkPos, Integer>> mostFirst = Comparator.comparingInt(e -> -e.getValue());
        return counts.entrySet().stream()
                .min(mostFirst.thenComparingInt(e -> e.getKey().x()).thenComparingInt(e -> e.getKey().z()))
                .map(Map.Entry::getKey);
    }

    /**
     * The lowest corners (y unused) of all footprints outside the pen, within the radius and inside the village boxes,
     * in search order.
     */
    private static List<BlockPos> footprints(BoundingBox penBox, Collection<BoundingBox> villageBoxes, int radius) {
        List<BlockPos> corners = new ArrayList<>();
        for (int r = 1; r <= radius; r++) {
            // x and z are the footprint's lowest corner, so the low side starts one block further out.
            for (int x = penBox.minX() - r - 1; x <= penBox.maxX() + r; x++) {
                for (int z = penBox.minZ() - r - 1; z <= penBox.maxZ() + r; z++) {
                    if (Math.max(gap(x, penBox.minX(), penBox.maxX()), gap(z, penBox.minZ(), penBox.maxZ())) != r) continue;
                    if (insideVillage(x, z, villageBoxes)) corners.add(new BlockPos(x, 0, z));
                }
            }
        }
        return corners;
    }

    /** Distance from the two cells {@code from, from + 1} to the range {@code min..max}; 0 when they overlap it. */
    private static int gap(int from, int min, int max) {
        return Math.max(0, Math.max(min - (from + 1), from - max));
    }

    private static boolean insideVillage(int x, int z, Collection<BoundingBox> villageBoxes) {
        for (int i = 0; i < 4; i++) {
            int cx = x + (i & 1);
            int cz = z + (i >> 1);
            if (villageBoxes.stream().noneMatch(box -> inColumn(box, cx, cz))) return false;
        }
        return true;
    }

    private static boolean inColumn(BoundingBox box, int x, int z) {
        return x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ();
    }

    private static boolean fits(Rideable.Grid grid, int x, int y, int z, int headroom) {
        for (int i = 0; i < 4; i++) {
            int cx = x + (i & 1);
            int cz = z + (i >> 1);
            if (grid.kind(cx, y - 1, cz) != Rideable.Kind.FLOOR) return false;
            for (int layer = 0; layer < headroom; layer++) {
                if (grid.kind(cx, y + layer, cz) != Rideable.Kind.AIR) return false;
            }
        }
        return true;
    }
}
