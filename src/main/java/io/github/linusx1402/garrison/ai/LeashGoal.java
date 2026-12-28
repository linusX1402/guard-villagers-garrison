package io.github.linusx1402.garrison.ai;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import tallestegg.guardvillagers.common.entities.Guard;

/** Ends a chase once the guard is beyond its limit. Claims no flags, so it runs alongside combat. */
public final class LeashGoal extends Goal {
    private final Guard guard;

    public LeashGoal(Guard guard) {
        this.guard = guard;
    }

    @Override
    public boolean canUse() {
        LivingEntity target = guard.getTarget();
        if (target == null) return false;
        DutyState state = DutyState.of(guard);
        if (!state.isReturning()) return false;
        DutyZone zone = state.activeZone(guard);
        return zone != null && !state.mayTarget(guard, zone, target);
    }

    @Override
    public boolean canContinueToUse() {
        return false;
    }

    @Override
    public void start() {
        // A target goal left running would remember the dropped enemy and block new targets.
        List.copyOf(guard.targetSelector.getAvailableGoals()).forEach(WrappedGoal::stop);
        TargetingGoals.forget(guard);
        guard.setTarget(null);
        guard.getNavigation().stop();
    }
}
