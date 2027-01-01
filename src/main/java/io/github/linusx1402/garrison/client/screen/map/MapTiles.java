package io.github.linusx1402.garrison.client.screen.map;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * The pure arithmetic behind the terrain tiles and the composed map image: which chunks a view shows, in which order
 * they are sampled, and which block a pixel of the composed image stands for. No Minecraft classes.
 */
public final class MapTiles {
    /** Side of the composed image in pixels. */
    public static final int TEX = 512;
    /** Blocks along a tile edge: one tile per chunk. */
    public static final int TILE = 16;
    /** Most tiles kept: the 128 x 128 chunks of the largest map plus a margin. */
    public static final int MAX_TILES = 130 * 130;

    private MapTiles() {}

    /** A rectangle of chunks, both corners inclusive. */
    public record Range(int minX, int minZ, int maxX, int maxZ) {
        public int count() {
            return Math.max(0, maxX - minX + 1) * Math.max(0, maxZ - minZ + 1);
        }

        public boolean contains(int cx, int cz) {
            return cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ;
        }
    }

    public static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    public static int keyX(long key) {
        return (int) (key >> 32);
    }

    public static int keyZ(long key) {
        return (int) key;
    }

    /** The chunks inside the bounds of a map. */
    public static Range boundsChunks(MapProjection bounds) {
        return new Range(
                Math.floorDiv(bounds.minX(), TILE),
                Math.floorDiv(bounds.minZ(), TILE),
                Math.floorDiv(bounds.minX() + 2 * bounds.halfSize() - 1, TILE),
                Math.floorDiv(bounds.minZ() + 2 * bounds.halfSize() - 1, TILE));
    }

    /** The chunks a square view of {@code span} blocks from ({@code minX}, {@code minZ}) touches, cut to the bounds. */
    public static Range visible(int minX, int minZ, int span, MapProjection bounds) {
        Range b = boundsChunks(bounds);
        return new Range(
                Math.max(b.minX(), Math.floorDiv(minX, TILE)),
                Math.max(b.minZ(), Math.floorDiv(minZ, TILE)),
                Math.min(b.maxX(), Math.floorDiv(minX + span - 1, TILE)),
                Math.min(b.maxZ(), Math.floorDiv(minZ + span - 1, TILE)));
    }

    /** The block a pixel column (or row) of the composed image stands for. */
    public static int blockAt(int viewMin, int span, int pixel) {
        return viewMin + (int) Math.floorDiv((long) pixel * span, (long) TEX);
    }

    /** Blocks per pixel of the composed image; below 1 when the view is smaller than the image. */
    public static double blocksPerPixel(int span) {
        return (double) span / TEX;
    }

    /** The packed chunk keys, the one nearest to the block ({@code x}, {@code z}) first. */
    public static List<Long> nearestFirst(Collection<Long> keys, double x, double z) {
        List<Long> out = new ArrayList<>(keys);
        out.sort(Comparator.comparingDouble(k -> {
            double dx = keyX(k) * TILE + TILE / 2.0 - x;
            double dz = keyZ(k) * TILE + TILE / 2.0 - z;
            return dx * dx + dz * dz;
        }));
        return out;
    }

    /** Most tiles kept while a view of {@code view} tiles is shown: {@link #MAX_TILES}, never less than twice the view. */
    public static int cap(int view) {
        return Math.max(MAX_TILES, 2 * view);
    }

    /** The keys to drop so that only the {@code keep} nearest to the block ({@code x}, {@code z}) stay; empty when there are no more than that. */
    public static List<Long> farthest(Collection<Long> keys, int keep, double x, double z) {
        if (keys.size() <= keep) return List.of();
        List<Long> sorted = nearestFirst(keys, x, z);
        return new ArrayList<>(sorted.subList(Math.max(0, keep), sorted.size()));
    }
}
