package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Settlement guards attack a player on the settlement's blacklist on sight, inside its radius, while PvP is on.
 *
 * <p>Claims no flags, so it never blocks the base target goals (retaliation stays as it is): it only sets a target while
 * the guard has none, remembers that it did, and drops that target once the rule stops holding. A target of any other
 * goal is never touched. Scans the server's player list every 10 ticks.
 */
public final class BlacklistTargetGoal extends Goal {
    private static final int SCAN_INTERVAL = 10;
    private final Guard guard;
    /** The player this goal made the target; null when the current target (if any) is somebody else's choice. */
    private UUID ours;

    public BlacklistTargetGoal(Guard guard) {
        this.guard = guard;
    }

    @Override
    public boolean canUse() {
        return guard.level() instanceof ServerLevel && guard.hasData(ModAttachments.GUARD_DUTY);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        release();
    }

    @Override
    public void tick() {
        if (!(guard.level() instanceof ServerLevel level)) return;
        LivingEntity target = guard.getTarget();
        if (ours != null) {
            if (target == null || !target.getUUID().equals(ours)) {
                ours = null;
            } else if (!(target instanceof ServerPlayer p) || !BlacklistTargets.applies(guard, p, true)) {
                release();
            }
        }
        if (ours != null || target != null && !target.isRemoved() && target.isAlive()) return;
        if (guard.isDeadOrDying() || (guard.tickCount + guard.getId()) % SCAN_INTERVAL != 0) return;
        ServerPlayer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            double d = guard.distanceToSqr(p);
            if (d < bestDistance && BlacklistTargets.applies(guard, p, true)) {
                best = p;
                bestDistance = d;
            }
        }
        if (best == null) return;
        // A guard that follows the blacklisted player stops: it is no longer theirs to command.
        if (guard.isFollowing() && (guard.getData(ModAttachments.GUARD_DUTY).leader().filter(best.getUUID()::equals).isPresent() || guard.getOwner() == best)) {
            GuardOrders.endUntrustedFollow(guard);
        }
        guard.setTarget(best);
        if (guard.getTarget() == best) ours = best.getUUID();
    }

    private void release() {
        if (ours != null && guard.getTarget() != null && guard.getTarget().getUUID().equals(ours)) {
            guard.setTarget(null);
            guard.getNavigation().stop();
        }
        ours = null;
    }
}
