package io.github.linusx1402.garrison.model;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * The patrol spacing rule: a new route point may be at most {@code maxSpacing} blocks (horizontal distance, height
 * ignored) from each neighbour it is placed between. Pure; the limit is passed in because the config is not
 * readable in plain unit tests.
 */
public final class PatrolSpacing {
    private PatrolSpacing() {}

    public static boolean tooFar(BlockPos a, BlockPos b, int maxSpacing) {
        long dx = (long) a.getX() - b.getX();
        long dz = (long) a.getZ() - b.getZ();
        return dx * dx + dz * dz > (long) maxSpacing * maxSpacing;
    }

    /**
     * True when the closing link of a CLOSED route (one with a join: last point to the join point) is longer than
     * {@code maxSpacing}. An open route (no join) has no checked closing link (M3d-S4): only consecutive points count.
     * Under two points: no link.
     */
    public static boolean closingTooFar(java.util.List<BlockPos> points, java.util.Optional<Integer> join, int maxSpacing) {
        int n = points.size();
        if (n < 2) return false;
        if (join.isEmpty()) return false;
        int target = Math.max(0, Math.min(join.get(), n - 2));
        return tooFar(points.get(n - 1), points.get(target), maxSpacing);
    }

    /** True when the new point is too far from the previous neighbour or from the next one (when there is one). */
    public static boolean violates(BlockPos point, @Nullable BlockPos previous, @Nullable BlockPos next, int maxSpacing) {
        return previous != null && tooFar(point, previous, maxSpacing) || next != null && tooFar(point, next, maxSpacing);
    }
}
