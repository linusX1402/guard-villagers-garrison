package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Where a guard may be posted: the one floor rule shared by the client preview, the server checks and the area preview.
 * A spot is the lower of two air blocks; the floor is the block below it. Common code: no client classes.
 */
public final class Footing {
    private static final double EPS = 1e-4;
    private static final double THIN_TOP = 2.0 / 16.0;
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

    /**
     * The spot an aimed-at block means: the block itself when a guard can stand in it (snow layers, grass, flowers, ferns,
     * carpets and other replaceable or very thin blocks; the lower half for double plants), else the block above it.
     */
    public static BlockPos spotFor(BlockGetter level, BlockPos aimed) {
        BlockState state = level.getBlockState(aimed);
        if (!isSpotBlock(level, aimed, state)) return aimed.above();
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                && isSpotBlock(level, aimed.below(), level.getBlockState(aimed.below()))) {
            return aimed.below();
        }
        return aimed;
    }

    /** The aimed block with the upper half of a double plant replaced by its lower half; used to find existing spots. */
    public static BlockPos lowerHalf(BlockGetter level, BlockPos aimed) {
        BlockState state = level.getBlockState(aimed);
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                && level.getBlockState(aimed.below()).is(state.getBlock()) ? aimed.below() : aimed;
    }

    public static boolean hasHeadroom(BlockGetter level, BlockPos spot) {
        BlockState state = level.getBlockState(spot);
        if (!isSpotBlock(level, spot, state)) return false;
        BlockPos above = spot.above();
        if (!level.getBlockState(above).getCollisionShape(level, above).isEmpty()) return false;
        // Standing on a snow layer or carpet lifts the guard, so the block two above must be free as well.
        if (collisionTop(level, spot, state) > EPS) {
            BlockPos two = spot.above(2);
            return level.getBlockState(two).getCollisionShape(level, two).isEmpty();
        }
        return true;
    }

    /** A block a guard may stand in: no collision, or a replaceable (snow, grass...) or very thin (carpet) one. */
    private static boolean isSpotBlock(BlockGetter level, BlockPos pos, BlockState state) {
        if (!state.getFluidState().isEmpty()) return false;
        double top = collisionTop(level, pos, state);
        if (top <= EPS) return true;
        if (top >= 0.75 - EPS) return false;
        return state.canBeReplaced() || top <= THIN_TOP + EPS;
    }

    private static double collisionTop(BlockGetter level, BlockPos pos, BlockState state) {
        VoxelShape shape = state.getCollisionShape(level, pos);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    /** Pure geometry: a footprint covering at least 1/16..15/16 on both axes and a top between 0.75 and 1. */
    public static boolean isNearFull(double minX, double maxX, double minZ, double maxZ, double top) {
        return minX <= INSET + EPS && maxX >= 1 - INSET - EPS
                && minZ <= INSET + EPS && maxZ >= 1 - INSET - EPS
                && top >= 0.75 - EPS && top <= 1 + EPS;
    }
}
