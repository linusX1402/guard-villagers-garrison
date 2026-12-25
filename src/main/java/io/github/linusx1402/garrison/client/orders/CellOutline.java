package io.github.linusx1402.garrison.client.orders;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Arrays;
import java.util.TreeMap;
import java.util.function.LongToIntFunction;
import net.minecraft.core.BlockPos;

/**
 * Turns a set of block cells into one merged top-face outline: an edge is drawn only where the neighbour at the same
 * height is missing (so shared sides, and cells of overlapping areas, vanish), and the faint fill is a handful of greedy
 * rectangles per height. Cells are {@link BlockPos#asLong} keys of the standable spot. Pure geometry, no client classes.
 */
public final class CellOutline {
    /** The top face sits this far above the spot's floor level, so it does not z-fight with the block below. */
    public static final double TOP = 0.02;
    /** How much the hover layer is raised over the territory layer. */
    public static final double HOVER_LIFT = 0.03;

    private CellOutline() {}

    public static long key(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    /** Outer edges and merged fill of {@code cells} at {@code y + TOP + lift}. A colour of 0 skips that part. */
    public static void draw(LongSet cells, Scene scene, int lineArgb, int fillArgb, double lift) {
        draw(cells, NO_LIFT, scene, lineArgb, fillArgb, lift);
    }

    /**
     * Like {@link #draw(LongSet, Scene, int, int, double)}, with a per-cell height {@code sixteenths.applyAsInt(cell)}
     * (0..15) added to the cell's face, for spots whose own block has a top (snow layers, carpet). An edge is also drawn
     * where the same-height neighbour has a different lift, and the fill is grouped by (y, lift).
     */
    public static void draw(LongSet cells, LongToIntFunction sixteenths, Scene scene, int lineArgb, int fillArgb, double lift) {
        if (cells.isEmpty()) return;
        long[] sorted = cells.toLongArray();
        Arrays.sort(sorted);
        if (lineArgb != 0) edges(sorted, cells, sixteenths, scene, lineArgb, lift, false);
        if (fillArgb != 0) fill(sorted, sixteenths, scene, fillArgb, lift);
    }

    private static final LongToIntFunction NO_LIFT = c -> 0;

    /** Only the outer edges of a flat cell set, all at the absolute height {@code y} (cell heights are ignored). */
    public static void ring(LongSet cells, Scene scene, int lineArgb, double y) {
        if (cells.isEmpty() || lineArgb == 0) return;
        long[] sorted = cells.toLongArray();
        Arrays.sort(sorted);
        edges(sorted, cells, NO_LIFT, scene, lineArgb, y, true);
    }

    /** The one rule for "inside a radius": block offset (dx, dz) from the centre lies within {@code radius}, boundary included. */
    public static boolean insideDisc(int dx, int dz, int radius) {
        return (long) dx * dx + (long) dz * dz <= (long) radius * radius;
    }

    /** Largest {@code dx >= 0} with {@link #insideDisc} for this row {@code dz}, or -1 when the row is outside the disc. */
    public static int halfWidth(int dz, int radius) {
        int w = (int) Math.sqrt(Math.max(0.0, (double) radius * radius - (double) dz * dz));
        while (w >= 0 && !insideDisc(w, dz, radius)) w--;
        if (w < 0) return -1;
        while (insideDisc(w + 1, dz, radius)) w++;
        return w;
    }

    /** The block columns of a circle: every offset within {@code radius} of the centre, boundary included, at height 0. */
    public static LongSet circleFootprint(int cx, int cz, int radius) {
        LongSet out = new LongOpenHashSet();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (insideDisc(dx, dz, radius)) out.add(key(cx + dx, 0, cz + dz));
            }
        }
        return out;
    }

    private static void edges(long[] sorted, LongSet cells, LongToIntFunction lifts, Scene scene, int argb, double yValue, boolean absolute) {
        for (long c : sorted) {
            int x = BlockPos.getX(c);
            int y = BlockPos.getY(c);
            int z = BlockPos.getZ(c);
            int own = absolute ? 0 : lifts.applyAsInt(c);
            double h = absolute ? yValue : y + own / 16.0 + TOP + yValue;
            if (!same(cells, lifts, key(x - 1, y, z), own, absolute)) scene.line(x, h, z, x, h, z + 1, argb);
            if (!same(cells, lifts, key(x + 1, y, z), own, absolute)) scene.line(x + 1, h, z, x + 1, h, z + 1, argb);
            if (!same(cells, lifts, key(x, y, z - 1), own, absolute)) scene.line(x, h, z, x + 1, h, z, argb);
            if (!same(cells, lifts, key(x, y, z + 1), own, absolute)) scene.line(x, h, z + 1, x + 1, h, z + 1, argb);
        }
    }

    private static boolean same(LongSet cells, LongToIntFunction lifts, long neighbour, int ownLift, boolean absolute) {
        return cells.contains(neighbour) && (absolute || lifts.applyAsInt(neighbour) == ownLift);
    }

    private static void fill(long[] sorted, LongToIntFunction lifts, Scene scene, int argb, double lift) {
        // Level key: y * 16 + sixteenths, so levels sort by their drawn height.
        TreeMap<Long, LongOpenHashSet> levels = new TreeMap<>();
        for (long c : sorted) {
            long level = BlockPos.getY(c) * 16L + lifts.applyAsInt(c);
            levels.computeIfAbsent(level, k -> new LongOpenHashSet()).add(columnKey(BlockPos.getX(c), BlockPos.getZ(c)));
        }
        for (var level : levels.entrySet()) {
            double h = level.getKey() / 16.0 + TOP + lift;
            LongOpenHashSet free = level.getValue();
            long[] seeds = free.toLongArray();
            Arrays.sort(seeds);
            LongOpenHashSet used = new LongOpenHashSet();
            for (long seed : seeds) {
                if (used.contains(seed)) continue;
                int x0 = columnX(seed);
                int z0 = columnZ(seed);
                int x1 = x0;
                while (free.contains(columnKey(x1 + 1, z0)) && !used.contains(columnKey(x1 + 1, z0))) x1++;
                int z1 = z0;
                while (rowFree(free, used, x0, x1, z1 + 1)) z1++;
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) used.add(columnKey(x, z));
                }
                scene.quad(argb, x0, h, z0, x1 + 1, h, z0, x1 + 1, h, z1 + 1, x0, h, z1 + 1);
            }
        }
    }

    private static boolean rowFree(LongSet free, LongSet used, int x0, int x1, int z) {
        for (int x = x0; x <= x1; x++) {
            long k = columnKey(x, z);
            if (!free.contains(k) || used.contains(k)) return false;
        }
        return true;
    }

    /** Orders by z, then x. */
    private static long columnKey(int x, int z) {
        return ((long) z << 32) | ((long) x + (1L << 31));
    }

    private static int columnX(long k) {
        return (int) ((k & 0xFFFFFFFFL) - (1L << 31));
    }

    private static int columnZ(long k) {
        return (int) (k >> 32);
    }
}
