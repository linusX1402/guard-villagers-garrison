package io.github.linusx1402.garrison.ai;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's spear charge, aimed at the enemy's body instead of its eyes.
 *
 * <p>Why: the base goal looks at the target's eyes, so a guard facing a zombie of its own height tilted its head and
 * lance upwards. Level with the guard's own eyes, clamped into the target's bounding box, the guard looks straight
 * ahead at an enemy of equal height and up or down only when the enemy really stands higher or lower.
 */
public class GuardSpearGoal extends Guard.PassiveMobSpearUseGoal<Guard> {
    private final Guard guard;
    private final SpearManeuver maneuver;
    private final double chargeSpeed;

    public GuardSpearGoal(Guard guard, double chargeSpeed, double repositionSpeed, float approachDistance, float inRangeDistance) {
        super(guard, chargeSpeed, repositionSpeed, approachDistance, inRangeDistance);
        this.guard = guard;
        this.maneuver = new SpearManeuver(guard);
        this.chargeSpeed = chargeSpeed;
    }

    @Override
    public boolean canUse() {
        if (guard.isPassenger()) return super.canUse();
        // Blocking decides first; a jab (melee goal) also beats a charge in melee range, inside the spear's minimum reach
        // or when the charge could not reach the kinetic damage threshold.
        if (maneuver.blocking() || maneuver.yielding() || !super.canUse()) return false;
        LivingEntity target = guard.getTarget();
        return target != null && !maneuver.jabBetter(target, chargeSpeed);
    }

    @Override
    public boolean canContinueToUse() {
        if (guard.isPassenger()) return super.canContinueToUse();
        return !maneuver.blocking() && !maneuver.yielding() && super.canContinueToUse();
    }

    @Override
    public void start() {
        maneuver.reset();
        super.start();
    }

    @Override
    public void stop() {
        // The base stop ends any item use, also the shield that made this goal yield.
        boolean shieldUp = !guard.isPassenger() && maneuver.blocking();
        super.stop();
        if (shieldUp) guard.startUsingItem(InteractionHand.OFF_HAND);
    }

    @Override
    public void tick() {
        // The selector re-checks canContinueToUse only every other tick, so the target can be gone (dead, cleared)
        // while the goal still runs; the base tick dereferences it without a check.
        LivingEntity target = guard.getTarget();
        if (target == null || !guard.isPassenger() && maneuver.blocking()) return;
        // On foot: end the charge on contact, step back facing the enemy, charge again (a mounted guard keeps the base charge).
        if (!guard.isPassenger() && maneuver.tick(target, super::start)) return;
        target = guard.getTarget();
        if (target == null) return;
        // The base tick also turns the head at once, toward the eyes; undo that tilt, the look control aims it now.
        float pitch = guard.getXRot();
        super.tick();
        target = guard.getTarget();
        if (target == null) return;
        guard.setXRot(pitch);
        double y = Math.clamp(guard.getEyeY(), target.getY(), target.getY() + target.getBbHeight());
        guard.getLookControl().setLookAt(target.getX(), y, target.getZ(), 30.0F, 30.0F);
    }
}
