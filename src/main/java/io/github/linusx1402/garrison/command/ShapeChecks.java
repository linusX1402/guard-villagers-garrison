package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.rules.Footing;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The shape and spot checks territories and camps share (extracted from {@link TerritoryService}). Each returns the
 * refusal key of the {@code message.guardvillagersgarrison.territory.*} family, or null when the check passes. The reach
 * from a centre (settlement or camp) is each caller's own rule and runs between the bounds and the player checks.
 */
public final class ShapeChecks {
    /** Coordinates beyond this are never valid in a world; it keeps the arithmetic far from overflow. */
    static final int COORD_LIMIT = 30_000_000;

    private ShapeChecks() {}

    /** World bounds and the size limits of a shape ({@code shape_bounds}, {@code shape_size}). */
    public static @Nullable String shapeProblem(ServerLevel level, Area area) {
        long minY;
        long maxY;
        switch (area) {
            case RectArea r -> {
                if (!inCoordRange(r.minX(), r.maxX(), r.minZ(), r.maxZ())) return "shape_bounds";
                if ((long) r.maxX() - r.minX() + 1 > Limits.RECT_SIDE || (long) r.maxZ() - r.minZ() + 1 > Limits.RECT_SIDE
                        || (long) r.maxY() - r.minY() + 1 > Limits.SHAPE_HEIGHT) return "shape_size";
                minY = r.minY();
                maxY = r.maxY();
            }
            case CircleArea c -> {
                if (!inCoordRange((long) c.centerX() - c.radius(), (long) c.centerX() + c.radius(),
                        (long) c.centerZ() - c.radius(), (long) c.centerZ() + c.radius())) return "shape_bounds";
                if (c.radius() < 1 || c.radius() > Limits.CIRCLE_RADIUS || (long) c.maxY() - c.minY() + 1 > Limits.SHAPE_HEIGHT) {
                    return "shape_size";
                }
                minY = c.minY();
                maxY = c.maxY();
            }
        }
        if (minY < level.getMinY() || maxY > level.getMaxY()) return "shape_bounds";
        return null;
    }

    /** The nearest point of the shape is farther than {@link NetLimits#ORDERS_REACH} from the player ({@code shape_far_player}). */
    public static boolean farFromPlayer(ServerPlayer player, Area area) {
        BlockPos at = player.blockPosition();
        return area.distance(at.getX(), at.getY(), at.getZ()) > NetLimits.ORDERS_REACH;
    }

    /** A post or patrol point outside the world ({@code shape_bounds}). */
    public static @Nullable String spotBounds(ServerLevel level, BlockPos pos) {
        if (Math.abs(pos.getX()) > COORD_LIMIT || Math.abs(pos.getZ()) > COORD_LIMIT
                || pos.getY() < level.getMinY() || pos.getY() > level.getMaxY()) return "shape_bounds";
        return null;
    }

    /** Near the player, in a loaded chunk, with standing room: {@code shape_far_player}, {@code unloaded}, {@code no_floor} or a footing key. */
    public static @Nullable String spotProblem(ServerPlayer player, ServerLevel level, BlockPos pos) {
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > NetLimits.ORDERS_REACH * NetLimits.ORDERS_REACH) return "shape_far_player";
        // Checked before any block read: reading an unloaded chunk would load it.
        if (!level.isLoaded(pos)) return "unloaded";
        if (pos.getY() <= level.getMinY()) return "no_floor";
        Optional<String> footing = Footing.check(level, pos);
        return footing.orElse(null);
    }

    static boolean inCoordRange(long minX, long maxX, long minZ, long maxZ) {
        return Math.min(minX, minZ) >= -COORD_LIMIT && Math.max(maxX, maxZ) <= COORD_LIMIT;
    }
}
