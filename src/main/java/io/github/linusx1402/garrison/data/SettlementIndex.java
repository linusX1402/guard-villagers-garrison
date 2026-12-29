package io.github.linusx1402.garrison.data;

import io.github.linusx1402.garrison.model.Settlement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A region grid over settlement centres, per dimension, so a centre-distance query looks at a few cells instead of every
 * settlement. This is a distance query on the centres, not membership: who owns a block is decided by the claimed
 * chunks ({@code GarrisonData#settlementAt}). Used by the stray drift range. Derived, never saved. Answers like a
 * linear scan in insertion order: nearest first, on a tie the one registered first.
 */
public final class SettlementIndex {
    /** Cell edge in blocks. */
    static final int CELL = 256;
    /** A query that would touch more cells than this is cheaper as a scan of every settlement. */
    private static final int MAX_CELLS = 64 * 64;

    private record Entry(Settlement settlement, long order) {}

    private final Map<ResourceKey<Level>, Map<Long, List<Entry>>> cells = new HashMap<>();
    private final Map<UUID, Entry> byId = new HashMap<>();
    private long nextOrder;

    public void add(Settlement s) {
        remove(s.id());
        Entry entry = new Entry(s, nextOrder++);
        byId.put(s.id(), entry);
        cells.computeIfAbsent(s.dimension(), d -> new HashMap<>())
                .computeIfAbsent(key(cell(s.center().getX()), cell(s.center().getZ())), k -> new ArrayList<>()).add(entry);
    }

    public void remove(UUID id) {
        Entry entry = byId.remove(id);
        if (entry == null) return;
        Settlement s = entry.settlement();
        Map<Long, List<Entry>> dimension = cells.get(s.dimension());
        if (dimension == null) return;
        long key = key(cell(s.center().getX()), cell(s.center().getZ()));
        List<Entry> list = dimension.get(key);
        if (list == null) return;
        list.remove(entry);
        if (list.isEmpty()) dimension.remove(key);
    }

    public int size() {
        return byId.size();
    }

    /**
     * Every centre within {@code radius} horizontal blocks, boundary included, nearest first (on a tie the one registered
     * first). Only the cells the radius touches are looked at, so a stray's scan of 512
     * blocks visits at most 5 x 5 cells; a radius that would touch more than {@code MAX_CELLS} cells scans every
     * settlement of the dimension instead.
     */
    public List<Settlement> within(ResourceKey<Level> dimension, BlockPos pos, int radius) {
        Map<Long, List<Entry>> dimensionCells = cells.get(dimension);
        if (dimensionCells == null || radius < 0) return List.of();
        long minX = cell((long) pos.getX() - radius);
        long maxX = cell((long) pos.getX() + radius);
        long minZ = cell((long) pos.getZ() - radius);
        long maxZ = cell((long) pos.getZ() + radius);
        List<Entry> found = new ArrayList<>();
        if ((maxX - minX + 1) * (maxZ - minZ + 1) > MAX_CELLS) {
            for (List<Entry> list : dimensionCells.values()) collect(list, pos, radius, found);
        } else {
            for (long x = minX; x <= maxX; x++) {
                for (long z = minZ; z <= maxZ; z++) {
                    List<Entry> list = dimensionCells.get(key(x, z));
                    if (list != null) collect(list, pos, radius, found);
                }
            }
        }
        found.sort(java.util.Comparator.<Entry>comparingDouble(e -> e.settlement().horizontalDistance(pos))
                .thenComparingLong(Entry::order));
        return found.stream().map(Entry::settlement).toList();
    }

    private static void collect(List<Entry> list, BlockPos pos, int radius, List<Entry> found) {
        for (Entry e : list) {
            if (e.settlement().horizontalDistance(pos) <= radius) found.add(e);
        }
    }
    private static long cell(long blocks) {
        return Math.floorDiv(blocks, (long) CELL);
    }

    private static long key(long cellX, long cellZ) {
        return (cellX << 32) ^ (cellZ & 0xFFFFFFFFL);
    }
}
