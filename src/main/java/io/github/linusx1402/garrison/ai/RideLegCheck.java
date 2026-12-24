package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.RideCheck;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * One leg of the mounted path checker: compares the horse path with the foot path and, when the leg fails, names the
 * cells to highlight. Takes its tolerances as parameters; the caller reads the config.
 */
public final class RideLegCheck {
    private RideLegCheck() {}

    /** @param blockers empty when rideable; at least one entry otherwise (UNLOADED / UNREACHABLE when no cell is to blame) */
    public record LegResult(boolean rideable, List<RideCheck.Blocker> blockers) {}

    public static LegResult check(ServerLevel level, BlockPos from, BlockPos to, double factor, double slack) {
        if (!level.hasChunkAt(from) || !level.hasChunkAt(to)) {
            return new LegResult(false, List.of(new RideCheck.Blocker(level.hasChunkAt(from) ? to : from, Rideable.Reason.UNLOADED)));
        }
        Optional<RideProbe.Measured> foot = RideProbe.footPath(level, from, to);
        if (foot.isEmpty()) {
            // Not even a guard can walk it: not a ride problem, but the leg cannot be assigned either.
            return new LegResult(false, List.of(RideCheck.unreachable(from)));
        }
        OptionalDouble horse = RideProbe.horsePathLength(level, from, to);
        if (RideCheck.legRideable(horse, foot.get().length(), factor, slack)) return new LegResult(true, List.of());
        List<RideCheck.Blocker> blockers =
                RideCheck.findBlockers(new LevelRideGrid(level), foot.get().nodes(), RideCheck.MAX_BLOCKERS);
        if (blockers.isEmpty()) blockers = List.of(RideCheck.unreachable(from));
        return new LegResult(false, blockers);
    }
}
