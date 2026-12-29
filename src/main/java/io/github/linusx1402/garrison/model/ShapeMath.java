package io.github.linusx1402.garrison.model;

import net.minecraft.core.BlockPos;

/**
 * Config-free horizontal geometry of shapes (areas, posts, patrol points) around a centre. The camp's radius limit uses it;
 * settlements check their shapes against the claimed chunks instead (see {@code LandShapes}).
 */
public final class ShapeMath {
    private ShapeMath() {}

    /** Horizontal distance from (cx, cz) to the farthest point of the area: far corner of a rectangle, far edge of a circle. */
    public static double farthest(Area area, long cx, long cz) {
        return switch (area) {
            case RectArea r -> Math.hypot(Math.max(Math.abs(r.minX() - cx), Math.abs(r.maxX() - cx)),
                    Math.max(Math.abs(r.minZ() - cz), Math.abs(r.maxZ() - cz)));
            case CircleArea c -> Math.hypot(c.centerX() - cx, c.centerZ() - cz) + c.radius();
        };
    }

    /** Horizontal distance from the centre to a spot. */
    public static double distance(BlockPos pos, BlockPos centre) {
        return Math.hypot(pos.getX() - centre.getX(), pos.getZ() - centre.getZ());
    }

    /** True when any point of the route lies farther than {@code reach} from the centre. */
    public static boolean routeBeyond(PatrolRoute route, BlockPos centre, int reach) {
        for (BlockPos p : route.points()) if (distance(p, centre) > reach) return true;
        return false;
    }
}
