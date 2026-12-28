package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/** Some guards of a group focus witches and evokers (S4 fills it in). */
public final class CasterFocus {
    private CasterFocus() {}

    public static void install(Guard guard) {}

    /** The guard has a live, unpaused claim. */
    public static boolean holds(Guard guard) { return false; }

    public static boolean vetoes(Guard guard, LivingEntity newTarget) { return false; }

    /** Drops the guard's claim. */
    public static void release(Guard guard) {}
}
