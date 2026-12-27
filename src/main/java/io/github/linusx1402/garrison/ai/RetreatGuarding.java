package io.github.linusx1402.garrison.ai;

import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Seam of the retreat: what the hands do while the guard flees and rests. The default does nothing (the base mod's own
 * goals keep eating and shield use); the next step adds shield up while backing off and potions. {@code threat} may be null.
 */
final class RetreatGuarding {
    private RetreatGuarding() {}

    static void flee(Guard guard, net.minecraft.world.entity.@org.jspecify.annotations.Nullable LivingEntity threat) {}

    static void rest(Guard guard, net.minecraft.world.entity.@org.jspecify.annotations.Nullable LivingEntity threat) {}

    /** The retreat ended or the guard was cornered: put anything away that the other methods took out. */
    static void end(Guard guard) {}
}
