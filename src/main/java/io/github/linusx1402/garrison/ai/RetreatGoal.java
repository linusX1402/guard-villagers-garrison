package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.RetreatRules;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Runs while a hurt guard flees or rests (priority 1: above duty, repair, food and combat). It moves along what
 * {@link RetreatState} decided; the state also ends the retreat and handles the cornered fight (the goal then stops).
 */
public final class RetreatGoal extends Goal {
    private final Guard guard;

    public RetreatGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return RetreatState.of(guard).moves(guard);
    }

    @Override
    public boolean canContinueToUse() {
        return guard.isAlive() && RetreatState.of(guard).moves(guard);
    }

    @Override
    public boolean isInterruptable() {
        return false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        RetreatGuarding.end(guard);
    }

    @Override
    public void tick() {
        if (!(guard.level() instanceof ServerLevel level)) return;
        RetreatState state = RetreatState.of(guard);
        if (state.phase() != RetreatRules.Phase.REST && RetreatGuarding.backOff(guard, state.threat(level))) return;
        if (state.phase() == RetreatRules.Phase.REST && ViewerHoldGoal.heldByViewer(guard)) guard.getNavigation().stop(); // stay in reach
        else state.steer(guard, level);
        if (state.phase() == RetreatRules.Phase.REST) RetreatGuarding.rest(guard, state.threat(level));
        else RetreatGuarding.flee(guard, state.threat(level));
    }
}
