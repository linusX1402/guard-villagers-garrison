package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.Rideable;
import io.github.linusx1402.garrison.rules.StrollPick;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import org.jspecify.annotations.Nullable;

/** Stroll targets for a guard on its own horse: only cells the horse can stand on (phase A's {@link Rideable}). */
public final class MountedStroll {
    /** How many random candidates a stroll round tries before staying put. */
    public static final int CANDIDATES = 8;

    private MountedStroll() {}

    public static boolean rideableAt(LevelReader level, BlockPos pos) {
        return Rideable.check(new LevelRideGrid(level), pos.getX(), pos.getY(), pos.getZ()).isEmpty();
    }

    /** A candidate with {@code headroom} free blocks, what the guard's mount needs. */
    public static @Nullable BlockPos pick(LevelReader level, List<BlockPos> candidates, int headroom) {
        LevelRideGrid grid = new LevelRideGrid(level);
        return StrollPick.pick(candidates, p -> Rideable.check(grid, p.getX(), p.getY(), p.getZ(), headroom).isEmpty());
    }
}
