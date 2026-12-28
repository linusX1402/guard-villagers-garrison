package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.RideCheck;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * One leg of the mounted path checker: compares the horse path with the foot path and, when the leg fails, names the
 * cells to highlight. Takes its tolerances as parameters; the caller reads the config.
 *
 * <p>A leg longer than one probe search is split at intermediate rideable spots and judged leniently: it is refused only
 * when a sub-leg fails with a named blocking cell.
 */
public final class RideLegCheck {
    /** Spacing of the intermediate points of a long leg (below {@link RideProbe#MAX_LEG} minus the follow range margin). */
    private static final double SPLIT_SPACING = 56.0;
    /** How far from the straight line an intermediate spot is searched. */
    private static final int SPOT_RADIUS = 8;
    private static final int SPOT_HEIGHT = 8;
    /** Margin around the leg's box when looking for chunks that are not ready. */
    private static final int CHUNK_MARGIN = 16;

    private RideLegCheck() {}

    /** @param blockers empty when rideable; at least one entry otherwise (UNLOADED / UNREACHABLE when no cell is to blame) */
    public record LegResult(boolean rideable, List<RideCheck.Blocker> blockers) {}

    /** For a horse. */
    public static LegResult check(ServerLevel level, BlockPos from, BlockPos to, double factor, double slack) {
        return check(level, from, to, factor, slack, MountKind.HORSE);
    }

    public static LegResult check(ServerLevel level, BlockPos from, BlockPos to, double factor, double slack, MountKind kind) {
        if (!LevelRideGrid.isReady(level, from) || !LevelRideGrid.isReady(level, to)) {
            return new LegResult(false, List.of(new RideCheck.Blocker(LevelRideGrid.isReady(level, from) ? to : from, Rideable.Reason.UNLOADED)));
        }
        if (RideProbe.fitsOneSearch(from, to)) return checkOne(level, from, to, factor, slack, kind);
        return checkLong(level, from, to, factor, slack, kind);
    }

    /** A leg longer than one search: judged piece by piece, refused only on a named blocking cell. */
    private static LegResult checkLong(ServerLevel level, BlockPos from, BlockPos to, double factor, double slack, MountKind kind) {
        int pieces = (int) Math.ceil(Math.sqrt(from.distSqr(to)) / SPLIT_SPACING);
        List<BlockPos> points = new ArrayList<>();
        points.add(from);
        for (int i = 1; i < pieces; i++) {
            double t = (double) i / pieces;
            BlockPos line = new BlockPos(
                    (int) Math.round(from.getX() + (to.getX() - from.getX()) * t),
                    (int) Math.round(from.getY() + (to.getY() - from.getY()) * t),
                    (int) Math.round(from.getZ() + (to.getZ() - from.getZ()) * t));
            if (!LevelRideGrid.isReady(level, line)) {
                return new LegResult(false, List.of(new RideCheck.Blocker(line, Rideable.Reason.UNLOADED)));
            }
            points.add(findSpot(level, line, kind.headroom())); // null: no spot, the neighbouring sub-legs are not judged
        }
        points.add(to);
        for (int i = 0; i + 1 < points.size(); i++) {
            BlockPos a = points.get(i);
            BlockPos b = points.get(i + 1);
            if (a == null || b == null || !RideProbe.fitsOneSearch(a, b)) continue;
            LegResult r = checkOne(level, a, b, factor, slack, kind);
            if (r.rideable()) continue;
            boolean named = r.blockers().stream().anyMatch(bl -> bl.reason() != Rideable.Reason.UNREACHABLE);
            if (named) return r;
        }
        return new LegResult(true, List.of());
    }

    /** A rideable spot near {@code line}: within {@link #SPOT_RADIUS} horizontally and {@link #SPOT_HEIGHT} vertically, open sky first. */
    private static BlockPos findSpot(ServerLevel level, BlockPos line, int headroom) {
        var grid = new LevelRideGrid(level);
        BlockPos any = null;
        for (int r = 0; r <= SPOT_RADIUS; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = line.getX() + dx;
                    int z = line.getZ() + dz;
                    if (!LevelRideGrid.isReady(level, new BlockPos(x, line.getY(), z))) continue;
                    for (int k = 0; k <= 2 * SPOT_HEIGHT; k++) {
                        int y = line.getY() + ((k & 1) == 0 ? k / 2 : -(k + 1) / 2);
                        // A real standing spot: the slope tolerance alone would also accept a node inside the ground.
                        if (grid.kind(x, y, z) != Rideable.Kind.AIR || grid.kind(x, y - 1, z) != Rideable.Kind.FLOOR) continue;
                        if (Rideable.check(grid, x, y, z, headroom).isPresent()) continue;
                        BlockPos spot = new BlockPos(x, y, z);
                        if (level.canSeeSky(spot.above(headroom))) return spot;
                        if (any == null) any = spot;
                    }
                }
            }
            // Open sky wins over a nearer spot only within the same ring; a covered spot is kept as a fallback.
            if (any != null && r >= 2) return any;
        }
        return any;
    }

    private static LegResult checkOne(ServerLevel level, BlockPos from, BlockPos to, double factor, double slack, MountKind kind) {
        Optional<RideProbe.Measured> foot = RideProbe.footPath(level, from, to);
        if (foot.isEmpty()) {
            // Not even a guard can walk it, or a chunk in between is not ready.
            return new LegResult(false, List.of(missingChunk(level, from, to).orElseGet(() -> RideCheck.unreachable(from))));
        }
        OptionalDouble horse = RideProbe.mountPathLength(level, from, to, kind);
        if (RideCheck.legRideable(horse, foot.get().length(), factor, slack)) return new LegResult(true, List.of());
        List<RideCheck.Blocker> blockers =
                RideCheck.findBlockers(new LevelRideGrid(level), foot.get().nodes(), RideCheck.MAX_BLOCKERS, kind.headroom());
        // No cell to blame: a chunk that is not ready near the leg is the likelier cause than the terrain.
        if (blockers.isEmpty()) blockers = List.of(missingChunk(level, from, to).orElseGet(() -> RideCheck.unreachable(from)));
        return new LegResult(false, blockers);
    }

    /** An UNLOADED blocker in the first chunk that is not ready in the box between the end points (plus a margin). */
    private static Optional<RideCheck.Blocker> missingChunk(ServerLevel level, BlockPos a, BlockPos b) {
        int minCx = (Math.min(a.getX(), b.getX()) - CHUNK_MARGIN) >> 4;
        int maxCx = (Math.max(a.getX(), b.getX()) + CHUNK_MARGIN) >> 4;
        int minCz = (Math.min(a.getZ(), b.getZ()) - CHUNK_MARGIN) >> 4;
        int maxCz = (Math.max(a.getZ(), b.getZ()) + CHUNK_MARGIN) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) {
                    return Optional.of(new RideCheck.Blocker(new BlockPos(cx * 16 + 8, a.getY(), cz * 16 + 8), Rideable.Reason.UNLOADED));
                }
            }
        }
        return Optional.empty();
    }
}
