package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.ShapeReach;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.Optional;

/**
 * Mirrors the cheap parts of the server's shape checks so the preview can turn red with a reason. Feedback only:
 * the server decides. Not mirrored because the client does not know them:
 * loaded chunks, and who may edit the territory. Results are keys under {@code message.guardvillagersgarrison.territory.}.
 */
public final class ClientChecks {
    private static final long COORD_LIMIT = 30_000_000L;

    private ClientChecks() {}

    public static Optional<String> checkArea(Area area, int areasSoFar, int px, int py, int pz, int worldMinY, int worldMaxY) {
        if (areasSoFar >= Limits.AREAS_PER_TERRITORY) return Optional.of("limit_areas");
        long minX, maxX, minZ, maxZ, minY, maxY;
        switch (area) {
            case RectArea r -> {
                minX = r.minX(); maxX = r.maxX(); minY = r.minY(); maxY = r.maxY(); minZ = r.minZ(); maxZ = r.maxZ();
                if (!inRange(minX, maxX, minZ, maxZ)) return Optional.of("shape_bounds");
                if (maxX - minX + 1 > Limits.RECT_SIDE || maxZ - minZ + 1 > Limits.RECT_SIDE
                        || maxY - minY + 1 > Limits.SHAPE_HEIGHT) return Optional.of("shape_size");
            }
            case CircleArea c -> {
                minX = (long) c.centerX() - c.radius(); maxX = (long) c.centerX() + c.radius();
                minZ = (long) c.centerZ() - c.radius(); maxZ = (long) c.centerZ() + c.radius();
                minY = c.minY(); maxY = c.maxY();
                if (!inRange(minX, maxX, minZ, maxZ)) return Optional.of("shape_bounds");
                if (c.radius() < 1 || c.radius() > Limits.CIRCLE_RADIUS || maxY - minY + 1 > Limits.SHAPE_HEIGHT) {
                    return Optional.of("shape_size");
                }
            }
        }
        if (minY < worldMinY || maxY > worldMaxY) return Optional.of("shape_bounds");
        if (area.distance(px, py, pz) > NetLimits.ORDERS_REACH) return Optional.of("shape_far_player");
        return Optional.empty();
    }

    /** Posts and patrol points; the floor and headroom checks need the level and live in the caller. */
    public static Optional<String> checkSpot(int x, int y, int z, int countSoFar, int limit, double distanceToPlayer,
                                             int worldMinY, int worldMaxY) {
        if (countSoFar >= limit) return Optional.of(limit == Limits.POSTS_PER_TERRITORY ? "limit_posts" : "limit_patrol");
        if (Math.abs((long) x) > COORD_LIMIT || Math.abs((long) z) > COORD_LIMIT || y < worldMinY || y > worldMaxY) {
            return Optional.of("shape_bounds");
        }
        if (distanceToPlayer > NetLimits.ORDERS_REACH) return Optional.of("shape_far_player");
        return Optional.empty();
    }


    /** Areas: the farthest point must lie within {@code reach} horizontal blocks of the settlement centre. */
    public static Optional<String> checkReach(Area area, net.minecraft.core.BlockPos centre, int reach) {
        return ShapeReach.farthest(area, centre.getX(), centre.getZ()) > reach ? Optional.of("shape_far_centre") : Optional.empty();
    }

    /**
     * Posts and patrol points. {@code route} is the route a point is added to (null for a post or a new route): a route
     * that already has a point beyond the reach cannot be extended, whatever the new point's distance.
     */
    public static Optional<String> checkReach(net.minecraft.core.BlockPos spot, @org.jetbrains.annotations.Nullable PatrolRoute route,
                                              net.minecraft.core.BlockPos centre, int reach) {
        if (ShapeReach.distance(spot, centre) > reach) return Optional.of("shape_far_centre");
        if (route != null && ShapeReach.routeBeyond(route, centre, reach)) return Optional.of("route_beyond_reach");
        return Optional.empty();
    }

    /** Patrol spacing for a point inserted between {@code previous} and {@code next} (either may be null). */
    public static Optional<String> checkSpacing(net.minecraft.core.BlockPos point, net.minecraft.core.BlockPos previous,
                                                net.minecraft.core.BlockPos next, int maxSpacing) {
        return io.github.linusx1402.garrison.model.PatrolSpacing.violates(point, previous, next, maxSpacing)
                ? Optional.of("patrol_spacing") : Optional.empty();
    }

    /** Patrol spacing of the closing link (last point to join point or point 0) of a route as it would be after the edit. */
    public static Optional<String> checkClosing(java.util.List<net.minecraft.core.BlockPos> points,
                                                Optional<Integer> join, int maxSpacing) {
        return io.github.linusx1402.garrison.model.PatrolSpacing.closingTooFar(points, join, maxSpacing)
                ? Optional.of("patrol_spacing") : Optional.empty();
    }

    private static boolean inRange(long minX, long maxX, long minZ, long maxZ) {
        return Math.min(minX, minZ) >= -COORD_LIMIT && Math.max(maxX, maxZ) <= COORD_LIMIT;
    }
}
