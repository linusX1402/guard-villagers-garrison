package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/** Target switching: install, veto and forget. All do nothing while {@code targetSwitching} is off. */
public final class TargetingGoals {
    private static final Map<Guard, TargetingGoal> GOALS = new WeakHashMap<>();

    private TargetingGoals() {}

    public static void install(Guard guard) {
        if (!GarrisonConfig.TARGET_SWITCHING.get()) return;
        TargetingGoal goal = new TargetingGoal(guard);
        GOALS.put(guard, goal);
        // On the target selector, last in order: after HurtByTargetGoal took the target over, in the same selector tick.
        guard.targetSelector.addGoal(6, goal);
    }

    /**
     * Runs inside LivingChangeTargetEvent, so it never sets a target. Cancels a change to a low priority enemy while the
     * held target is a present danger, and a hit-triggered change the switching rules would not make.
     */
    public static boolean vetoes(Guard guard, LivingEntity newTarget) {
        if (!GarrisonConfig.TARGET_SWITCHING.get()) return false;
        TargetingGoal goal = GOALS.get(guard);
        return goal != null && goal.vetoes(newTarget);
    }

    /** Drops the remembered target after a deliberate clear (leash, retreat, drink). */
    public static void forget(Guard guard) {
        if (!GarrisonConfig.TARGET_SWITCHING.get()) return;
        TargetingGoal goal = GOALS.get(guard);
        if (goal != null) goal.forget();
    }
}
