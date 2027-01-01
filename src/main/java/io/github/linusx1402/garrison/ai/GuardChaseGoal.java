package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.RavagerRules;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's melee chase with two changes. A guard that rides chases at full horse speed (modifier 1.0): the base speed
 * is fixed and private, so the navigation's speed is set again after the base goal has issued its path. A guard with a
 * spear looks at the middle of the enemy's body: between charges it jabs through this goal, and the base looks at the eyes.
 */
public class GuardChaseGoal extends Guard.GuardMeleeGoal {
    private static final double MOUNTED_SPEED = 1.0;

    /** Ticks since the ravager {@link #awaited} came close (or last bit) without a bite. */
    private int waited;
    private @Nullable Ravager awaited;

    public GuardChaseGoal(Guard guard, double footSpeed, boolean followIfNotSeen) {
        super(guard, footSpeed, followIfNotSeen);
    }

    @Override
    public boolean canUse() {
        return super.canUse() && !holdsBack();
    }

    @Override
    public boolean canContinueToUse() {
        return super.canContinueToUse() && !holdsBack();
    }

    /** Close to a roar nobody walks up to the ravager: the guards are leaving (or have left) its roar box. One without a way out fights on. */
    private boolean holdsBack() {
        return guard.getTarget() instanceof Ravager r && RavagerRules.holdsBack(RavagerRules.phase(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick()),
                RavagerRules.ticksToRoar(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick()))
                && !RavagerEvadeGoal.foundNoWayOut(guard);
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
        countWait(target);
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

    /** Counts on when the ravager steps back a little: only a bite or another target starts the wait again. */
    private void countWait(@Nullable LivingEntity target) {
        Ravager r = target instanceof Ravager found ? found : null;
        if (r != awaited || r != null && r.getAttackTick() > 0) waited = 0;
        awaited = r;
        if (r != null && guard.distanceTo(r) <= RavagerRules.WAIT_REACH) waited++;
    }

    /** A shield that an axe disabled blocks nothing, so there is nothing to wait for. */
    private boolean shieldReady() {
        return guard.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) && (guard.shieldCoolDown <= 0 || guard.isUsingItem());
    }

    private boolean waitsForBite(Ravager r) {
        return RavagerRules.waitsForBite(RavagerRules.phase(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick()),
                shieldReady(), r.getTarget() == guard, waited);
    }

    private void fixSpeed() {
        if (guard.isPassenger()) guard.getNavigation().setSpeedModifier(MOUNTED_SPEED);
    }
}
