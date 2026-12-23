package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a guard may be posted: the one floor rule shared by the client preview, the server checks and the area preview.
 * A spot is the lower of two air blocks; the floor is the block below it. Common code: no client classes.
 */
public final class Footing {
    private static final double EPS = 1e-4;
    private static final double INSET = 1.0 / 16.0;

    private Footing() {}

    /** The refusal key ("no_floor" or "no_headroom"), or empty when a guard can stand at the spot. */
    public static Optional<String> check(BlockGetter level, BlockPos spot) {
        if (!isFloor(level, spot.below())) return Optional.of("no_floor");
        if (!hasHeadroom(level, spot)) return Optional.of("no_headroom");
        return Optional.empty();
    }

    public static boolean standable(BlockGetter level, BlockPos spot) {
        return check(level, spot).isEmpty();
    }

    /** Sturdy top face, any stairs (top or bottom half), or a near-full block such as soul sand, a path or farmland. */
    public static boolean isFloor(BlockGetter level, BlockPos below) {
        BlockState state = level.getBlockState(below);
        if (state.isFaceSturdy(level, below, Direction.UP)) return true;
        if (state.getBlock() instanceof StairBlock) return true;
        VoxelShape shape = state.getCollisionShape(level, below);
        if (shape.isEmpty()) return false;
        return isNearFull(shape.min(Direction.Axis.X), shape.max(Direction.Axis.X),
                shape.min(Direction.Axis.Z), shape.max(Direction.Axis.Z), shape.max(Direction.Axis.Y));
    }

    public static boolean hasHeadroom(BlockGetter level, BlockPos spot) {
        BlockPos above = spot.above();
        return level.getBlockState(spot).getCollisionShape(level, spot).isEmpty()
                && level.getBlockState(above).getCollisionShape(level, above).isEmpty();
    }

    /** Pure geometry: a footprint covering at least 1/16..15/16 on both axes and a top between 0.75 and 1. */
    public static boolean isNearFull(double minX, double maxX, double minZ, double maxZ, double top) {
        return minX <= INSET + EPS && maxX >= 1 - INSET - EPS
                && minZ <= INSET + EPS && maxZ >= 1 - INSET - EPS
                && top >= 0.75 - EPS && top <= 1 + EPS;
    }
}
