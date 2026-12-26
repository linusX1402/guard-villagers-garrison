package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Who a guard's spear must never hurt, knock back or unseat.
 *
 * <p>Why: the lunge sweeps everything in front of the guard, and the stab also unseats riders and pushes the target.
 * Players, villagers, golems, other guards and owned animals count as allies, and so does a mount carrying one. The
 * guard's own current target never does, so a hostile player or a villager the guard fights is still a target.
 */
public final class Allies {
    private Allies() {}

    public static boolean isAlly(Guard attacker, Entity other) {
        if (other == attacker) return false;
        return isAlly(attacker, other, 0);
    }

    private static boolean isAlly(Guard attacker, Entity other, int depth) {
        if (other == attacker.getTarget()) return false;
        if (kindIsAlly(other)) return true;
        // A mount is an ally while an ally rides it; nesting is shallow, the cap only guards against odd stacks.
        Entity rider = other.getFirstPassenger();
        return rider != null && depth < 4 && isAlly(attacker, rider, depth + 1);
    }

    /** Entities that are allies by what they are, independent of the attacker's target. */
    private static boolean kindIsAlly(Entity other) {
        return other instanceof Player
                || other instanceof AbstractVillager
                || other instanceof IronGolem
                || other instanceof Guard
                || other instanceof OwnableEntity ownable && ownable.getOwnerReference() != null;
    }
}
