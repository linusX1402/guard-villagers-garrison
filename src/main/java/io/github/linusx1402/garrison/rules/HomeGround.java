package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds the ground for a guard's home: a home is always on the ground. A position that is not really in the air (a guard
 * on a carpet, a bed, a trapdoor, in a low room) is kept as it is; only a position in the air drops to the first spot
 * below that is no longer in the air. Never loads chunks: the walk stops at the first unloaded block.
 */
public final class HomeGround {
    /** How far down the walk looks for a floor. */
    public static final int MAX_DROP = 24;

    private HomeGround() {}

    /**
     * @return {@code from} when it is not in the air; else the first position below that is no longer in the air (what a
     *         falling guard would stand on: a floor, a bottom slab, a carpet, a low room). Empty when that spot is in or
     *         above a fluid (no ground), when there is none within {@code maxDrop} blocks, or when the walk reaches an
     *         unloaded block. The walk never goes on below the first obstacle.
     */
    public static Optional<BlockPos> standingSpot(BlockGetter level, BlockPos from, int maxDrop, Predicate<BlockPos> loaded) {
        return walk(from, maxDrop, loaded, p -> inAir(level, p), p -> fluidAt(level, p) || fluidAt(level, p.below()));
    }

    /** True when neither the block at {@code spot} nor the one below has a collision shape or a fluid. */
    public static boolean inAir(BlockGetter level, BlockPos spot) {
        return passable(level, spot) && passable(level, spot.below());
    }

    private static boolean passable(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    private static boolean fluidAt(BlockGetter level, BlockPos pos) {
        return !level.getBlockState(pos).getFluidState().isEmpty();
    }

    /** The walk itself, with the world questions as predicates so it is tested without a level. */
    static Optional<BlockPos> walk(BlockPos from, int maxDrop, Predicate<BlockPos> loaded, Predicate<BlockPos> inAir,
            Predicate<BlockPos> fluid) {
        if (!loaded.test(from)) return Optional.empty();
        if (!inAir.test(from)) return Optional.of(from);
        for (int i = 1; i <= maxDrop; i++) {
            BlockPos p = from.below(i);
            if (!loaded.test(p)) return Optional.empty();
            if (inAir.test(p)) continue;
            return fluid.test(p) ? Optional.empty() : Optional.of(p);
        }
        return Optional.empty();
    }
}
