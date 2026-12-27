package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.RetreatRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Seam of the retreat: where a fleeing guard goes and at what speed. The default is a guard on foot. The next step
 * (followers, mounts) changes this class only; {@link RetreatGoal} and {@link RetreatState} do not know about it.
 */
final class RetreatMove {
    /** Speed modifier while running from a threat; {@link io.github.linusx1402.garrison.rules.GuardSpeed} still caps it. */
    static final double FLEE_SPEED = 1.0;
    /** Walking on to a refuge while safe. */
    static final double REST_SPEED = 0.6;
    private static final int AWAY_SPOTS = 10;
    private static final int AWAY_PATHS = 3;

    private RetreatMove() {}

    static double speed(RetreatRules.Phase phase) {
        return phase == RetreatRules.Phase.REST ? REST_SPEED : FLEE_SPEED;
    }

    /** A path to within a block of {@code target}, or null when there is none or it ends short. */
    static @Nullable Path pathTo(Guard guard, BlockPos target) {
        Path path = guard.getNavigation().createPath(target, 1);
        return path != null && path.canReach() ? path : null;
    }

    /** A path to a spot away from the threat on dry, safe ground (never water, lava or a portal), or null. The random spots
     *  can lie sideways or close by, so the ones farthest from the threat are tried first. */
    static @Nullable Path pathAway(Guard guard, LivingEntity threat) {
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < AWAY_SPOTS; i++) {
            Vec3 spot = DefaultRandomPos.getPosAway(guard, 16, 7, threat.position());
            if (spot == null) continue;
            if (spot.distanceToSqr(guard.position()) < 16) continue; // a spot at its own feet is no way out
            BlockPos pos = BlockPos.containing(spot);
            var level = guard.level();
            if (Mounts.ridesOwnMount(guard) && !MountedStroll.rideableAt(level, pos)) continue; // the horse must fit with its rider
            if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.below()).isEmpty()
                    || PortalAvoid.isPortal(level.getBlockState(pos)) || PortalAvoid.isPortal(level.getBlockState(pos.below()))) continue;
            spots.add(pos);
        }
        spots.sort(Comparator.comparingDouble((BlockPos p) -> threat.distanceToSqr(Vec3.atCenterOf(p))).reversed());
        for (BlockPos pos : spots.subList(0, Math.min(AWAY_PATHS, spots.size()))) {
            Path path = guard.getNavigation().createPath(pos, 0);
            if (path != null && path.canReach()) return path;
        }
        return null;
    }

    /**
     * The spot a following guard holds: 3 to 5 blocks behind its leader, seen from the threat (or from the guard when there is
     * none), on ground it can stand on. The nearest of a few distances and sideways steps wins; null when none is fit.
     */
    static @Nullable BlockPos behindSpot(Guard guard, LivingEntity leader, @Nullable LivingEntity threat) {
        Vec3 from = threat != null ? threat.position() : guard.position();
        double dx = leader.getX() - from.x;
        double dz = leader.getZ() - from.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) {
            dx = 1;
            dz = 0;
            len = 1;
        }
        dx /= len;
        dz /= len;
        var level = guard.level();
        boolean mounted = Mounts.ridesOwnMount(guard);
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (double distance : new double[] {4, 3, 5}) {
            for (double side : new double[] {0, 2, -2}) {
                double x = leader.getX() + dx * distance - dz * side;
                double z = leader.getZ() + dz * distance + dx * side;
                for (int dy : new int[] {0, -1, 1, -2, 2}) {
                    BlockPos pos = BlockPos.containing(x, leader.getY() + dy, z);
                    if (!standable(guard, pos) || mounted && !MountedStroll.rideableAt(level, pos)) continue;
                    double score = Math.abs(distance - 4) + Math.abs(side) + Math.abs(dy) * 0.5;
                    if (score < bestScore) {
                        bestScore = score;
                        best = pos;
                    }
                    break;
                }
            }
        }
        return best;
    }

    private static boolean standable(Guard guard, BlockPos pos) {
        var level = guard.level();
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getFluidState(pos).isEmpty() && !PortalAvoid.isPortal(level.getBlockState(pos))
                && !PortalAvoid.isPortal(level.getBlockState(pos.below()));
    }

    static boolean move(Guard guard, Path path, double speed) {
        return guard.getNavigation().moveTo(path, speed);
    }
}
