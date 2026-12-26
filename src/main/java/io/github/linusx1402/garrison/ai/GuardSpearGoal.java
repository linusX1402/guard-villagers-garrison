package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.SpearLane;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's spear charge, aimed at the enemy's body instead of its eyes.
 *
 * <p>Why: the base goal looks at the target's eyes, so a guard facing a zombie of its own height tilted its head and
 * lance upwards. Level with the guard's own eyes, clamped into the target's bounding box, the guard looks straight
 * ahead at an enemy of equal height and up or down only when the enemy really stands higher or lower.
 *
 * <p>Every guard keeps a clear lane: no charge starts, and a running one stops, while an ally (see {@link Allies}) stands
 * in the strip the spear sweeps towards the target. The guard falls back to its melee goal meanwhile. A guard on foot also
 * works around the charge (see {@link SpearManeuver}).
 */
public class GuardSpearGoal extends Guard.PassiveMobSpearUseGoal<Guard> {
    /** Ticks between entity searches for the lane check. */
    private static final int LANE_CHECK_INTERVAL = 2;

    private final Guard guard;
    private final SpearManeuver maneuver;
    private final double chargeSpeed;
    private boolean laneBlocked;
    private int laneCheckedAt = -LANE_CHECK_INTERVAL;
    private LivingEntity laneTarget;

    public GuardSpearGoal(Guard guard, double chargeSpeed, double repositionSpeed, float approachDistance, float inRangeDistance) {
        super(guard, chargeSpeed, repositionSpeed, approachDistance, inRangeDistance);
        this.guard = guard;
        this.maneuver = new SpearManeuver(guard);
        this.chargeSpeed = chargeSpeed;
    }

    @Override
    public boolean canUse() {
        if (guard.isPassenger()) return super.canUse() && !allyInLane();
        // Blocking decides first; a jab (melee goal) also beats a charge in melee range, inside the spear's minimum reach
        // or when the charge could not reach the kinetic damage threshold.
        if (maneuver.blocking() || maneuver.yielding() || !super.canUse()) return false;
        LivingEntity target = guard.getTarget();
        return target != null && !maneuver.jabBetter(target, chargeSpeed) && !allyInLane();
    }

    @Override
    public boolean canContinueToUse() {
        if (guard.isPassenger()) return super.canContinueToUse() && !allyInLane();
        return !maneuver.blocking() && !maneuver.yielding() && super.canContinueToUse() && !allyInLane();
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

    /** Whether an ally stands in the lane to the target; searched at most every other tick. */
    private boolean allyInLane() {
        int now = guard.tickCount;
        LivingEntity target = guard.getTarget();
        if (target == laneTarget && now - laneCheckedAt < LANE_CHECK_INTERVAL) return laneBlocked;
        laneCheckedAt = now;
        laneTarget = target;
        laneBlocked = computeAllyInLane();
        return laneBlocked;
    }

    private boolean computeAllyInLane() {
        LivingEntity target = guard.getTarget();
        if (target == null) return false;
        Vec3 from = guard.getEyePosition();
        Vec3 to = new Vec3(target.getX(), Math.clamp(from.y, target.getY(), target.getY() + target.getBbHeight()), target.getZ());
        double distance = from.distanceTo(to);
        if (distance < 1.0E-4) return false;
        Vec3 dir = to.subtract(from).scale(1.0 / distance);
        // Past the target too: a charge carries on through it. At least the spear's reach.
        double length = Math.max(SpearLane.REACH, distance + 1.0);
        double half = SpearLane.WIDTH / 2;
        Entity root = guard.getRootVehicle();
        // The target's own mount (or rider) is part of the target, not an ally in the way, even if tamed.
        Entity targetRoot = target.getRootVehicle();
        return !guard.level().getEntities(guard, SpearLane.bounds(from, dir, length, half),
                EntitySelector.NO_SPECTATORS.and(e -> PiercingWeapon.canHitEntity(guard, e)
                        && e.getRootVehicle() != root && e.getRootVehicle() != targetRoot
                        && Allies.isAlly(guard, e)
                        && SpearLane.inLane(from, dir, length, half, e.getBoundingBox()))).isEmpty();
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
        Camels.chargeModifier(guard).ifPresent(guard.getNavigation()::setSpeedModifier);
        target = guard.getTarget();
        if (target == null) return;
        guard.setXRot(pitch);
        double y = Math.clamp(guard.getEyeY(), target.getY(), target.getY() + target.getBbHeight());
        guard.getLookControl().setLookAt(target.getX(), y, target.getZ(), 30.0F, 30.0F);
    }
}
