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

    // ---- camp (M4-S3): the camp's own limits through the rule the server uses (CampRules); keys under message.guardvillagersgarrison. ----

    /** The camp area: the general shape checks (as a single area that replaces the old one), then every point within the camp radius. */
    public static Optional<String> checkCampArea(Area area, int px, int py, int pz, int worldMinY, int worldMaxY,
                                                 net.minecraft.core.BlockPos centre, int maxRadius) {
        Optional<String> general = checkArea(area, 0, px, py, pz, worldMinY, worldMaxY);
        if (general.isPresent()) return general;
        return io.github.linusx1402.garrison.rules.CampRules.areaFits(area, centre, maxRadius) ? Optional.empty() : Optional.of(CAMP_TOO_FAR);
    }

    /** A camp post: room for one more, inside the world, near the player, within the camp radius (not necessarily in the area). */
    public static Optional<String> checkCampPost(int x, int y, int z, int postsSoFar, int maxPosts, double distanceToPlayer,
                                                 int worldMinY, int worldMaxY, net.minecraft.core.BlockPos centre, int maxRadius) {
        if (!io.github.linusx1402.garrison.rules.CampRules.roomForPost(postsSoFar, maxPosts)) return Optional.of(CAMP_LIMIT_POSTS);
        Optional<String> general = checkSpot(x, y, z, 0, Integer.MAX_VALUE, distanceToPlayer, worldMinY, worldMaxY);
        if (general.isPresent()) return general;
        return io.github.linusx1402.garrison.rules.CampRules.postFits(new net.minecraft.core.BlockPos(x, y, z), centre, maxRadius)
                ? Optional.empty() : Optional.of(CAMP_TOO_FAR);
    }

    /**
     * A point of the camp's route: inside the world, near the player, within the camp radius (the post rule). The route's own
     * point and spacing limits are checked by the caller.
     */
    public static Optional<String> checkCampRoutePoint(int x, int y, int z, int pointsSoFar, double distanceToPlayer,
                                                       int worldMinY, int worldMaxY, net.minecraft.core.BlockPos centre, int maxRadius) {
        Optional<String> general = checkSpot(x, y, z, pointsSoFar, Limits.PATROL_POINTS, distanceToPlayer, worldMinY, worldMaxY);
        if (general.isPresent()) return general;
        return io.github.linusx1402.garrison.rules.CampRules.routePointFits(new net.minecraft.core.BlockPos(x, y, z), centre, maxRadius)
                ? Optional.empty() : Optional.of(CAMP_TOO_FAR);
    }

    /** Camp refusals carry this prefix; {@link #langKey} maps them under {@code camp.}, the rest under {@code territory.}. */
    public static final String CAMP = "camp.";
    public static final String CAMP_TOO_FAR = "camp.too_far";
    public static final String CAMP_LIMIT_POSTS = "camp.limit_posts";
    public static final String CAMP_LIMIT_ROUTES = "camp.limit_routes";
    public static final String CAMP_ROUTE_BEYOND = "camp.route_beyond_radius";
    public static final String CAMP_DUPLICATE = "camp.duplicate_spot";
    public static final String CAMP_OTHER_DIMENSION = "camp.camp_other_dimension";

    /** The full translation key of a check result. */
    public static String langKey(String result) {
        return "message.guardvillagersgarrison." + (result.startsWith(CAMP) ? result : "territory." + result);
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
