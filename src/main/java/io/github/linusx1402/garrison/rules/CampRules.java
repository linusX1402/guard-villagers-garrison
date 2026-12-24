package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.ShapeReach;
import net.minecraft.core.BlockPos;

/**
 * The camp's own limits (spec Phase 4). Pure: the config values ({@code campMaxRadius}, {@code campMaxPosts}) come in as
 * parameters, so the server, a client preview and unit tests share one rule. The general shape checks (world bounds,
 * size, standing room, reach from the player) are the territory ones, in {@code command/ShapeChecks}.
 */
public final class CampRules {
    /** Radius of the area a new camp starts with, unless {@code campMaxRadius} is smaller. */
    public static final int INITIAL_RADIUS = 12;
    /** Height of the starting area below and above the centre block, as the orders scroll's default selection. */
    public static final int INITIAL_BELOW = 2;
    public static final int INITIAL_ABOVE = 6;

    private CampRules() {}

    public static int initialRadius(int maxRadius) {
        return Math.max(1, Math.min(INITIAL_RADIUS, maxRadius));
    }

    /** The area a camp set up at {@code centre} starts with: a circle around the centre. */
    public static CircleArea initialArea(BlockPos centre, int maxRadius) {
        return CircleArea.of(centre.getX(), centre.getZ(), initialRadius(maxRadius), centre.getY() - INITIAL_BELOW,
                centre.getY() + INITIAL_ABOVE);
    }

    /**
     * True when every point of the area lies within {@code maxRadius} horizontal blocks of the centre: a circle with
     * {@code centre distance + radius <= maxRadius}, a rectangle whose four corners are all within it.
     */
    public static boolean areaFits(Area area, BlockPos centre, int maxRadius) {
        return ShapeReach.farthest(area, centre.getX(), centre.getZ()) <= maxRadius;
    }

    /** True when a post at {@code pos} lies within {@code maxRadius} horizontal blocks of the centre (it need not be inside the area). */
    public static boolean postFits(BlockPos pos, BlockPos centre, int maxRadius) {
        return ShapeReach.distance(pos, centre) <= maxRadius;
    }

    /** A camp holds at most one patrol route (P3). */
    public static final int MAX_ROUTES = 1;

    /** True when a route point at {@code pos} lies within {@code maxRadius} of the centre: the same rule as a post. */
    public static boolean routePointFits(BlockPos pos, BlockPos centre, int maxRadius) {
        return postFits(pos, centre, maxRadius);
    }

    /** True while the camp has fewer than {@link #MAX_ROUTES} routes. */
    public static boolean roomForRoute(int routes) {
        return routes < MAX_ROUTES;
    }

    /** True while the camp has fewer than {@code maxPosts} posts. */
    public static boolean roomForPost(int posts, int maxPosts) {
        return posts < maxPosts;
    }
}
