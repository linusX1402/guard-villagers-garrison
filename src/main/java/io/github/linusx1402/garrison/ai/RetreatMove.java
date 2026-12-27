package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.RetreatRules;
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
    private static final int AWAY_TRIES = 3;

    private RetreatMove() {}

    static double speed(RetreatRules.Phase phase) {
        return phase == RetreatRules.Phase.REST ? REST_SPEED : FLEE_SPEED;
    }

    /** A path to within a block of {@code target}, or null when there is none or it ends short. */
    static @Nullable Path pathTo(Guard guard, BlockPos target) {
        Path path = guard.getNavigation().createPath(target, 1);
        return path != null && path.canReach() ? path : null;
    }

    /** A path to a spot away from the threat on dry, safe ground (never water, lava or a portal), or null. */
    static @Nullable Path pathAway(Guard guard, LivingEntity threat) {
        for (int i = 0; i < AWAY_TRIES; i++) {
            Vec3 spot = DefaultRandomPos.getPosAway(guard, 16, 7, threat.position());
            if (spot == null) continue;
            if (spot.distanceToSqr(guard.position()) < 16) continue; // a spot at its own feet is no way out
            BlockPos pos = BlockPos.containing(spot);
            var level = guard.level();
            if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.below()).isEmpty()
                    || PortalAvoid.isPortal(level.getBlockState(pos)) || PortalAvoid.isPortal(level.getBlockState(pos.below()))) continue;
            Path path = guard.getNavigation().createPath(pos, 0);
            if (path != null && path.canReach()) return path;
        }
        return null;
    }

    static boolean move(Guard guard, Path path, double speed) {
        return guard.getNavigation().moveTo(path, speed);
    }
}
