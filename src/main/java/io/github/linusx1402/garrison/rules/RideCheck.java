package io.github.linusx1402.garrison.rules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.BlockPos;

/**
 * The decisions of the mounted path checker, pure: leg tolerance, area share and the blocking cells to highlight. The
 * probes that produce the path lengths and the config values that feed the parameters live elsewhere.
 */
public final class RideCheck {
    /** Cap on the blocking cells sent to the client. */
    public static final int MAX_BLOCKERS = 256;

    private RideCheck() {}

    /** A cell that stops a horse, with the reason. */
    public record Blocker(BlockPos pos, Rideable.Reason reason) {}

    /** A leg is rideable when a horse path exists and is at most {@code foot * detourFactor + detourSlack} long. */
    public static boolean legRideable(OptionalDouble horsePathLength, double footPathLength, double detourFactor, double detourSlack) {
        return horsePathLength.isPresent() && horsePathLength.getAsDouble() <= footPathLength * detourFactor + detourSlack;
    }

    /** Packs a column (x, z) into one long: x in the high half, z in the low half. */
    public static long pack(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public static int unpackX(long packed) {
        return (int) (packed >> 32);
    }

    public static int unpackZ(long packed) {
        return (int) packed;
    }

    /**
     * An area is rideable when the share of its standable cells that are rideable reaches {@code minShare} and the largest
     * 4-connected patch of rideable cells holds one 2 x 2 block (room for the horse itself).
     *
     * @param rideableCells columns packed with {@link #pack}
     */
    public static boolean areaRideable(Set<Long> rideableCells, int standableCells, double minShare) {
        if (standableCells <= 0 || rideableCells.isEmpty()) return false;
        if ((double) rideableCells.size() / standableCells < minShare) return false;
        Set<Long> seen = new HashSet<>();
        Set<Long> largest = Set.of();
        for (long start : rideableCells) {
            if (!seen.add(start)) continue;
            Set<Long> patch = new HashSet<>();
            ArrayDeque<Long> queue = new ArrayDeque<>();
            queue.add(start);
            patch.add(start);
            while (!queue.isEmpty()) {
                long c = queue.poll();
                int x = unpackX(c);
                int z = unpackZ(c);
                for (long n : new long[] {pack(x + 1, z), pack(x - 1, z), pack(x, z + 1), pack(x, z - 1)}) {
                    if (rideableCells.contains(n) && seen.add(n)) {
                        patch.add(n);
                        queue.add(n);
                    }
                }
            }
            if (patch.size() > largest.size()) largest = patch;
        }
        for (long c : largest) {
            int x = unpackX(c);
            int z = unpackZ(c);
            if (largest.contains(pack(x + 1, z)) && largest.contains(pack(x, z + 1)) && largest.contains(pack(x + 1, z + 1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The cells that make a foot path unrideable: for every node the cell {@link Rideable#checkDetailed} names, and for
     * every step too high or too deep the node it leads to (the node above for a drop). Deduplicated by position (first
     * reason wins) and capped at {@code max} (callers pass {@link #MAX_BLOCKERS}).
     */
    public static List<Blocker> findBlockers(Rideable.Grid g, List<BlockPos> footPath, int max) {
        return findBlockers(g, footPath, max, Rideable.HEADROOM);
    }

    /** {@link #findBlockers(Rideable.Grid, List, int)} for a mount that needs {@code headroom} free blocks. */
    public static List<Blocker> findBlockers(Rideable.Grid g, List<BlockPos> footPath, int max, int headroom) {
        Map<BlockPos, Rideable.Reason> found = new LinkedHashMap<>();
        BlockPos prev = null;
        for (BlockPos node : footPath) {
            if (found.size() >= max) break;
            if (prev != null) {
                int dy = node.getY() - prev.getY();
                var step = Rideable.step(dy);
                if (step.isPresent()) found.putIfAbsent(dy < 0 ? prev : node, step.get());
            }
            var failure = Rideable.checkDetailed(g, node.getX(), node.getY(), node.getZ(), headroom);
            failure.ifPresent(f -> found.putIfAbsent(new BlockPos(f.x(), f.y(), f.z()), f.reason()));
            prev = node;
        }
        List<Blocker> out = new ArrayList<>(Math.min(found.size(), max));
        for (var e : found.entrySet()) {
            if (out.size() >= max) break;
            out.add(new Blocker(e.getKey(), e.getValue()));
        }
        return out;
    }

    /** The blocker for a leg that failed without a named cell (no horse path, or too long a detour). */
    public static Blocker unreachable(BlockPos from) {
        return new Blocker(from, Rideable.Reason.UNREACHABLE);
    }
}
