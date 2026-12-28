package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/** Target switching (S3 fills it in). */
public final class TargetingGoals {
    private TargetingGoals() {}

    public static void install(Guard guard) {}

    /** Cancels a change to a low priority enemy while the remembered target is a present danger. */
    public static boolean vetoes(Guard guard, LivingEntity newTarget) { return false; }

    /** Drops the remembered target after a deliberate clear (leash, retreat, drink). */
    public static void forget(Guard guard) {}
}
