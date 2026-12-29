package io.github.linusx1402.garrison.land;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/**
 * Pure chunk-set geometry for settlement land: connectivity, padding, hole filling, bridging, borders.
 * No world access. Connectivity is 4-neighbour (diagonals do not connect); padding is 8-neighbour.
 */
public final class LandGeometry {
    /** Chunk side, in the direction of the block axes: NORTH is -z, SOUTH +z, WEST -x, EAST +x. */
    public enum Side {
        NORTH(0, -1),
        SOUTH(0, 1),
        WEST(-1, 0),
        EAST(1, 0);

        public final int dx;
        public final int dz;

        Side(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }
    }

    /** One boundary edge: the {@code side} of {@code chunk} faces a chunk that is not in the set. */
    public record Edge(ChunkPos chunk, Side side) {}

    /** Order x then z. */
    private static final Comparator<ChunkPos> ORDER =
            Comparator.<ChunkPos>comparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z);

    /** Neighbour order for BFS: x steps before z, lowest coordinate first. */
    private static final int[][] STEPS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    /** How far beyond the bounding box of the input a bridge path may wander. */
    private static final int BRIDGE_MARGIN = 16;

    /** Largest search box of one bridge path, in chunks (area). A bigger one is cut down to the two ends, then refused. */
    static final long MAX_BRIDGE_AREA = 160L * 160L;

    private LandGeometry() {}

    public static ChunkPos of(BlockPos pos) {
        return new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** 4-neighbour connectivity. Empty and single-chunk sets are connected. */
    public static boolean connected(Set<ChunkPos> chunks) {
        if (chunks.size() <= 1) return true;
        return flood(chunks, smallest(chunks)).size() == chunks.size();
    }

    /** The 4-connected component of {@code chunks} that contains {@code from}; empty if {@code from} is absent. */
    public static Set<ChunkPos> component(Set<ChunkPos> chunks, ChunkPos from) {
        if (!chunks.contains(from)) return new HashSet<>();
        return flood(chunks, from);
    }

    /** The ring of chunks that touch the set (8 neighbours), excluding the set itself. */
    public static Set<ChunkPos> padding(Set<ChunkPos> chunks) {
        Set<ChunkPos> ring = new HashSet<>();
        for (ChunkPos c : chunks) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    ChunkPos n = new ChunkPos(c.x() + dx, c.z() + dz);
                    if (!chunks.contains(n)) ring.add(n);
                }
            }
        }
        return ring;
    }

    /** True when {@code c} is in the set or any of its 8 neighbours is. */
    public static boolean inPaddingOrClaim(Set<ChunkPos> chunks, ChunkPos c) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (chunks.contains(new ChunkPos(c.x() + dx, c.z() + dz))) return true;
            }
        }
        return false;
    }

    /** The (2r+1)^2 chunks around {@code centre}. */
    public static Set<ChunkPos> square(ChunkPos centre, int radius) {
        Set<ChunkPos> out = new HashSet<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                out.add(new ChunkPos(centre.x() + dx, centre.z() + dz));
            }
        }
        return out;
    }

    /** The set plus its padding. */
    public static Set<ChunkPos> dilate(Set<ChunkPos> chunks) {
        Set<ChunkPos> out = new HashSet<>(chunks);
        out.addAll(padding(chunks));
        return out;
    }

    /**
     * The set plus every chunk enclosed by it: free chunks that a 4-neighbour flood from outside the bounding box
     * (grown by 1) cannot reach.
     */
    public static Set<ChunkPos> fillHoles(Set<ChunkPos> chunks) {
        if (chunks.isEmpty()) return new HashSet<>();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (ChunkPos c : chunks) {
            minX = Math.min(minX, c.x());
            maxX = Math.max(maxX, c.x());
            minZ = Math.min(minZ, c.z());
            maxZ = Math.max(maxZ, c.z());
        }
        minX--;
        minZ--;
        maxX++;
        maxZ++;
        Set<ChunkPos> outside = new HashSet<>();
        ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        ChunkPos corner = new ChunkPos(minX, minZ);
        outside.add(corner);
        queue.add(corner);
        while (!queue.isEmpty()) {
            ChunkPos c = queue.poll();
            for (int[] s : STEPS) {
                int nx = c.x() + s[0], nz = c.z() + s[1];
                if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;
                ChunkPos n = new ChunkPos(nx, nz);
                if (chunks.contains(n) || !outside.add(n)) continue;
                queue.add(n);
            }
        }
        Set<ChunkPos> out = new HashSet<>(chunks);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                ChunkPos c = new ChunkPos(x, z);
                if (!outside.contains(c)) out.add(c);
            }
        }
        return out;
    }

    /**
     * Joins every 4-connected component to the main one by the shortest path over chunks that are not
     * {@code blocked}. The main component holds {@code anchor}; if it is absent, the largest one (ties: lowest
     * x then z of its smallest chunk). Repeatedly the component nearest to the main one (Manhattan distance between
     * chunks, ties: lowest chunk x then z, main side first) is connected; a component with no path is dropped.
     * Paths stay within the bounding box of the input grown by {@value #BRIDGE_MARGIN} chunks. Deterministic.
     */
    public static Set<ChunkPos> bridge(Set<ChunkPos> chunks, ChunkPos anchor, Predicate<ChunkPos> blocked) {
        if (chunks.isEmpty()) return new HashSet<>();
        List<Set<ChunkPos>> parts = components(chunks);
        Set<ChunkPos> main = null;
        for (Set<ChunkPos> part : parts) {
            if (part.contains(anchor)) main = part;
        }
        if (main == null) {
            main = parts.get(0); // sorted: largest first, ties lowest smallest chunk
        }
        List<Set<ChunkPos>> rest = new ArrayList<>(parts);
        rest.remove(main);
        Set<ChunkPos> result = new HashSet<>(main);
        int[] box = bounds(chunks);
        while (!rest.isEmpty()) {
            Set<ChunkPos> best = null;
            ChunkPos bestA = null, bestB = null;
            int bestDist = Integer.MAX_VALUE;
            for (Set<ChunkPos> part : rest) {
                for (ChunkPos a : result) {
                    for (ChunkPos b : part) {
                        int d = Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z());
                        boolean better = d < bestDist
                                || (d == bestDist && (ORDER.compare(a, bestA) < 0
                                        || (ORDER.compare(a, bestA) == 0 && ORDER.compare(b, bestB) < 0)));
                        if (better) {
                            bestDist = d;
                            bestA = a;
                            bestB = b;
                            best = part;
                        }
                    }
                }
            }
            rest.remove(best);
            int[] pathBox = box;
            if (area(pathBox) > MAX_BRIDGE_AREA) {
                pathBox = bounds(Set.of(bestA, bestB));
                if (area(pathBox) > MAX_BRIDGE_AREA) continue; // too far to search: stays outside
            }
            List<ChunkPos> path = path(bestA, bestB, blocked, pathBox);
            if (path == null) continue; // cut off: stays outside
            result.addAll(path);
            result.addAll(best);
        }
        return result;
    }

    /** {@code square(centre, 1)} plus {@code required}, bridged to the centre. */
    public static Set<ChunkPos> minimalJoin(
            ChunkPos centre, Collection<ChunkPos> required, Predicate<ChunkPos> blocked) {
        Set<ChunkPos> set = square(centre, 1);
        set.addAll(required);
        return bridge(set, centre, blocked);
    }

    /** True when {@code chunks} minus {@code released} is not empty and not connected. */
    public static boolean splits(Set<ChunkPos> chunks, Set<ChunkPos> released) {
        Set<ChunkPos> rest = new HashSet<>(chunks);
        rest.removeAll(released);
        return !rest.isEmpty() && !connected(rest);
    }

    /** One edge per chunk side that faces a chunk outside the set, sorted by chunk x, z, side ordinal. */
    public static List<Edge> outline(Set<ChunkPos> chunks) {
        List<ChunkPos> sorted = new ArrayList<>(chunks);
        sorted.sort(ORDER);
        List<Edge> edges = new ArrayList<>();
        for (ChunkPos c : sorted) {
            for (Side side : Side.values()) {
                if (!chunks.contains(new ChunkPos(c.x() + side.dx, c.z() + side.dz))) edges.add(new Edge(c, side));
            }
        }
        return edges;
    }

    /** The component of {@code chunks} that holds {@code centre}; empty if the centre is absent. */
    public static Set<ChunkPos> keepCentrePart(Set<ChunkPos> chunks, ChunkPos centre) {
        return component(chunks, centre);
    }

    /**
     * {@code square(centre, radius)} minus blocked chunks, then the part that holds the centre. Empty when the
     * centre itself is blocked.
     */
    public static Set<ChunkPos> initialClaim(ChunkPos centre, int radius, Predicate<ChunkPos> blocked) {
        Set<ChunkPos> set = square(centre, radius);
        set.removeIf(blocked);
        return keepCentrePart(set, centre);
    }

    // ---- internals ----

    private static Set<ChunkPos> flood(Set<ChunkPos> chunks, ChunkPos from) {
        Set<ChunkPos> seen = new HashSet<>();
        ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        seen.add(from);
        queue.add(from);
        while (!queue.isEmpty()) {
            ChunkPos c = queue.poll();
            for (int[] s : STEPS) {
                ChunkPos n = new ChunkPos(c.x() + s[0], c.z() + s[1]);
                if (chunks.contains(n) && seen.add(n)) queue.add(n);
            }
        }
        return seen;
    }

    private static ChunkPos smallest(Collection<ChunkPos> chunks) {
        ChunkPos best = null;
        for (ChunkPos c : chunks) {
            if (best == null || ORDER.compare(c, best) < 0) best = c;
        }
        return best;
    }

    /** Components sorted: largest first, ties by the smallest chunk (x then z). */
    private static List<Set<ChunkPos>> components(Set<ChunkPos> chunks) {
        List<ChunkPos> sorted = new ArrayList<>(chunks);
        sorted.sort(ORDER);
        Set<ChunkPos> done = new HashSet<>();
        List<Set<ChunkPos>> parts = new ArrayList<>();
        for (ChunkPos c : sorted) {
            if (done.contains(c)) continue;
            Set<ChunkPos> part = flood(chunks, c);
            done.addAll(part);
            parts.add(part);
        }
        // Stable sort keeps the discovery order (by smallest chunk) for equal sizes.
        parts.sort(Comparator.comparingInt((Set<ChunkPos> p) -> p.size()).reversed());
        return parts;
    }

    private static long area(int[] box) {
        return (long) (box[2] - box[0] + 1) * (box[3] - box[1] + 1);
    }

    private static int[] bounds(Set<ChunkPos> chunks) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (ChunkPos c : chunks) {
            minX = Math.min(minX, c.x());
            maxX = Math.max(maxX, c.x());
            minZ = Math.min(minZ, c.z());
            maxZ = Math.max(maxZ, c.z());
        }
        return new int[] {minX - BRIDGE_MARGIN, minZ - BRIDGE_MARGIN, maxX + BRIDGE_MARGIN, maxZ + BRIDGE_MARGIN};
    }

    /** Shortest path from a to b (both included) over non-blocked chunks, or null. BFS, fixed neighbour order. */
    private static List<ChunkPos> path(ChunkPos a, ChunkPos b, Predicate<ChunkPos> blocked, int[] box) {
        Map<ChunkPos, ChunkPos> parent = new HashMap<>();
        ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
        parent.put(a, a);
        queue.add(a);
        while (!queue.isEmpty()) {
            ChunkPos c = queue.poll();
            if (c.equals(b)) break;
            for (int[] s : STEPS) {
                int nx = c.x() + s[0], nz = c.z() + s[1];
                if (nx < box[0] || nx > box[2] || nz < box[1] || nz > box[3]) continue;
                ChunkPos n = new ChunkPos(nx, nz);
                if (parent.containsKey(n)) continue;
                if (!n.equals(b) && blocked.test(n)) continue;
                parent.put(n, c);
                queue.add(n);
            }
        }
        if (!parent.containsKey(b)) return null;
        List<ChunkPos> path = new ArrayList<>();
        for (ChunkPos c = b; ; c = parent.get(c)) {
            path.add(c);
            if (c.equals(a)) break;
        }
        return path;
    }
}
