package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The one rule for what a guard on the back seat of a mount may do with its goals: it fights where it sits and goes
 * nowhere. Every goal that wants to move is held back, so the duty, follow, stroll, drift, return, food, repair and pickup
 * goals (ours and the base mod's, also those added later) need no check of their own. Shooting and melee goals stay.
 */
public final class GunnerGate {
    private GunnerGate() {}

    /** Whether the goal may run for a guard on the back seat. */
    public static boolean allowed(WrappedGoal wrapped) {
        Goal goal = wrapped.getGoal();
        if (goal instanceof GuardSpearGoal || goal instanceof LeashGoal) return false;
        if (goal instanceof Guard.RangedCrossbowAttackPassiveGoal<?> || goal instanceof Guard.GuardBowAttack
                || goal instanceof Guard.GuardMeleeGoal) return true;
        return !wrapped.getFlags().contains(Goal.Flag.MOVE);
    }

    /**
     * Once per tick before the goals: tells the goal selector whether the guard sits behind, and keeps the guard's own
     * navigation empty so that nothing it planned a moment ago walks on while it shoots.
     */
    static void sync(Guard guard) {
        // The gunner steering for an unseated driver holds still and fights from the saddle the same way.
        boolean gunner = Seats.isGunner(guard) || Seats.steersForDriver(guard);
        // Nobody else puts the speed back on a camel whose driver was just unseated.
        if (guard.tickCount % 10 == 0 && Seats.steersForDriver(guard)) Mounts.ensureModifiers(guard);
        GoalSelectorGate gate = (GoalSelectorGate) guard.goalSelector;
        if (gunner || gate.garrison$gunner()) {
            gate.garrison$setGunner(gunner);
            if (gunner && !guard.getNavigation().isDone()) guard.getNavigation().stop();
        }
    }

    /** Implemented by the goal selector through a mixin. */
    public interface GoalSelectorGate {
        boolean garrison$gunner();

        void garrison$setGunner(boolean gunner);
    }
}
