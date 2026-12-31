package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.RavagerRules;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's melee chase with two changes. A guard that rides chases at full horse speed (modifier 1.0): the base speed
 * is fixed and private, so the navigation's speed is set again after the base goal has issued its path. A guard with a
 * spear looks at the middle of the enemy's body: between charges it jabs through this goal, and the base looks at the eyes.
 */
public class GuardChaseGoal extends Guard.GuardMeleeGoal {
    private static final double MOUNTED_SPEED = 1.0;

    /** Ticks a ravager has stood in reach without biting. */
    private int inReach;

    public GuardChaseGoal(Guard guard, double footSpeed, boolean followIfNotSeen) {
        super(guard, footSpeed, followIfNotSeen);
    }

    @Override
    public void start() {
        super.start();
        fixSpeed();
    }

    @Override
    public void tick() {
        float pitch = guard.getXRot();
        super.tick();
        fixSpeed();
        LivingEntity target = guard.getTarget();
        inReach = target instanceof Ravager r && guard.isWithinMeleeAttackRange(r) && r.getAttackTick() == 0 ? inReach + 1 : 0;
        if (target == null || !SpearStab.holdsSpear(guard)) return;
        // Up close the base tick also turns the head to the eyes at once; undo that tilt, the look control aims it now.
        guard.setXRot(pitch);
        GuardSpearGoal.lookAtBody(guard, target);
    }

    @Override
    protected boolean canPerformAttack(LivingEntity target) {
        if (target instanceof Ravager ravager && waitsForBite(ravager)) return false;
        return super.canPerformAttack(target)
                || SpearStab.holdsSpear(guard) && isTimeToAttack() && SpearStab.reaches(guard, target) && guard.getSensing().hasLineOfSight(target);
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target) {
        if (!SpearStab.holdsSpear(guard)) {
            super.checkAndPerformAttack(target);
            return;
        }
        // As the base mod does it, but with the knockback of a spear.
        if (!canPerformAttack(target) || !(guard.level() instanceof ServerLevel level)) return;
        resetAttackCooldown();
        guard.stopUsingItem();
        if (guard.shieldCoolDown == 0) guard.shieldCoolDown = 8;
        SpearStab.jab(guard, level, target);
    }

    private boolean waitsForBite(Ravager r) {
        return RavagerRules.waitsForBite(RavagerRules.phase(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick()),
                guard.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS), r.getTarget() == guard, inReach);
    }

    private void fixSpeed() {
        if (guard.isPassenger()) guard.getNavigation().setSpeedModifier(MOUNTED_SPEED);
    }
}
