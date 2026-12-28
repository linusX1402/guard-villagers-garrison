package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Targets of guards that sit on a mount. A guard never attacks the mount it sits on, anyone riding it or any mount that
 * carries a guard (the base mod's hero goals made the guards of a released pair shoot at their own camel), unless that mount
 * also carries an enemy. The two riders of a pair share their enemy.
 */
public final class MountTargets {
    /** Ticks a hit on the pair counts as an attack on it. */
    private static final int ATTACK_MEMORY = 100;
    /** An enemy this close that attacks the pair is fought as well, whatever the zone says. */
    private static final double ATTACKER_RANGE = 8.0;
    private static final int SHARE_INTERVAL = 5;

    private MountTargets() {}

    /** True if the guard must not take this as its target: its own mount, a rider of it, or any mount that carries a guard. */
    public static boolean forbids(Guard guard, LivingEntity target) {
        Entity root = guard.getRootVehicle();
        if (root != guard && target.getRootVehicle() == root) return true;
        return carriesGuard(target) && !carriesEnemy(target);
    }

    private static boolean carriesGuard(LivingEntity target) {
        return target.getPassengers().stream().anyMatch(p -> p instanceof Guard);
    }

    private static boolean carriesEnemy(LivingEntity target) {
        return target.getPassengers().stream().anyMatch(p -> p instanceof Enemy && !(p instanceof Guard));
    }

    /** The enemy the guard fights now, or one that attacks it, its mount or its partner within 8 blocks. */
    static boolean engages(Guard guard, LivingEntity target) {
        if (target == guard.getTarget()) return true;
        return guard.distanceTo(target) <= ATTACKER_RANGE && attacksPair(guard, target);
    }

    private static boolean attacksPair(Guard guard, LivingEntity target) {
        Entity root = guard.getRootVehicle();
        if (target instanceof Mob mob && mob.getTarget() != null && (mob.getTarget() == root || root.hasPassenger(mob.getTarget()))) return true;
        if (hurtBy(root, target)) return true;
        for (Entity passenger : root.getPassengers()) {
            if (hurtBy(passenger, target)) return true;
        }
        return false;
    }

    private static boolean hurtBy(Entity victim, LivingEntity attacker) {
        return victim instanceof LivingEntity living && living.getLastHurtByMob() == attacker
                && living.tickCount - living.getLastHurtByMobTimestamp() < ATTACK_MEMORY;
    }

    /** Every tick of a guard on a mount: drops a forbidden target, and lets a rider without a target take the pair's enemy. */
    static void tick(Guard guard) {
        if (!guard.isPassenger()) return;
        LivingEntity target = guard.getTarget();
        if (target != null && forbids(guard, target)) {
            guard.setTarget(null);
            return;
        }
        if (target != null || guard.tickCount % SHARE_INTERVAL != 0) return;
        Entity root = guard.getRootVehicle();
        if (shared(guard, root)) return;
        for (Entity passenger : root.getPassengers()) {
            if (passenger != guard && passenger instanceof Guard other && shared(guard, other)) return;
        }
    }

    /**
     * Takes the enemy the other one fights, or the hostile mob that hit it, if this guard may fight it. A player, guard or
     * animal that hit the mount or the partner (often by accident) is no enemy for that alone.
     */
    private static boolean shared(Guard guard, Entity other) {
        LivingEntity candidate = null;
        if (other instanceof Mob mob && mob.getTarget() != null && mob.getTarget().isAlive()) candidate = mob.getTarget();
        else if (other instanceof LivingEntity living && living.getLastHurtByMob() instanceof Enemy && living.getLastHurtByMob().isAlive()
                && living.tickCount - living.getLastHurtByMobTimestamp() < ATTACK_MEMORY) {
            candidate = living.getLastHurtByMob();
        }
        if (candidate == null || candidate == guard || forbids(guard, candidate)) return false;
        // The partner's target is only worth taking if it is an enemy at all: the event vetoes zone, retreat and the like.
        guard.setTarget(candidate);
        return guard.getTarget() == candidate;
    }
}
