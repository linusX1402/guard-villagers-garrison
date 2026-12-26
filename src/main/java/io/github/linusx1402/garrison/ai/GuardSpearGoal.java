package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.MountedSpeedRules;
import io.github.linusx1402.garrison.rules.SpearJab;
import io.github.linusx1402.garrison.rules.SpearLane;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's spear charge, aimed at the middle of the enemy's body instead of its eyes.
 *
 * <p>Why: the base goal looks at the target's eyes, so a guard facing a zombie of its own height tilted its head and
 * lance upwards, and a rider above a lower enemy aimed at the top of its head. The body centre is hit whatever the height.
 * A mounted guard runs its own charge (see {@link #tickMounted}) at one speed, with a steeper head tilt.
 *
 * <p>Every guard keeps a clear lane: no charge starts, and a running one stops, while an ally (see {@link Allies}) stands
 * in the strip the spear sweeps towards the target. The guard falls back to its melee goal meanwhile. A guard on foot also
 * works around the charge (see {@link SpearManeuver}).
 */
public class GuardSpearGoal extends Guard.PassiveMobSpearUseGoal<Guard> {
    /** Ticks between entity searches for the lane check. */
    private static final int LANE_CHECK_INTERVAL = 2;
    /** The one speed modifier of a mounted charge: approach, charge and ride away (1.0 = what a player gets riding the horse). */
    private static final double MOUNTED_SPEED = 1.0;
    private static final int MOUNT_DISTANCE = 2;
    private static final int AWAY_CANDIDATES = 12;
    private static final int RIDE_RANGE = 14;
    /** Blocks a charge needs between the guard and its enemy. */
    private static final double CHARGE_ROOM = 8.0;
    /** Closer than this the enemy is inside the spear's minimum reach. */
    private static final double TOO_CLOSE = 2.0;
    /** Ticks a hit counts as this charge's hit: the guard rides on instead of jabbing. */
    private static final int HIT_MEMORY = 20;
    private static final int JAB_COOLDOWN = 20;
    private static final double MAX_FLEEING_TIME = Goal.reducedTickDelay(100);
    /** Head tilt (degrees) toward the target: a rider sits high above an enemy on foot. Too steep loses damage (the horse motion is projected on the look vector). */
    private static final float MOUNTED_MAX_TILT = 60.0F;
    private static final float FOOT_MAX_TILT = 30.0F;

    private final Guard guard;
    private final SpearManeuver maneuver;
    private final double chargeSpeed;
    private final double approachMin;
    private final double inRangeSq;
    private MountedCharge mounted;
    private int nextJab;
    private boolean laneBlocked;
    private int laneCheckedAt = -LANE_CHECK_INTERVAL;
    private LivingEntity laneTarget;

    public GuardSpearGoal(Guard guard, double chargeSpeed, double repositionSpeed, float approachDistance, float inRangeDistance) {
        super(guard, chargeSpeed, repositionSpeed, approachDistance, inRangeDistance);
        this.guard = guard;
        this.maneuver = new SpearManeuver(guard);
        this.chargeSpeed = chargeSpeed;
        this.approachMin = approachDistance;
        this.inRangeSq = (double) inRangeDistance * inRangeDistance;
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
        if (guard.isPassenger()) return mounted != null && !mounted.done && ableToAttack() && !allyInLane();
        return !maneuver.blocking() && !maneuver.yielding() && super.canContinueToUse() && !allyInLane();
    }

    @Override
    public void start() {
        maneuver.reset();
        mounted = new MountedCharge();
        super.start();
    }

    @Override
    public void stop() {
        // The base stop ends any item use, also the shield that made this goal yield.
        mounted = null;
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
        Vec3 to = new Vec3(target.getX(), aimY(target), target.getZ());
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
        if (target == null) return;
        if (guard.isPassenger()) {
            tickMounted(target);
            return;
        }
        if (maneuver.blocking()) return;
        // On foot: end the charge on contact, step back facing the enemy, charge again.
        if (maneuver.tick(target, super::start)) return;
        target = guard.getTarget();
        if (target == null) return;
        // The base tick also turns the head at once, toward the eyes; undo that tilt, the look control aims it now.
        float pitch = guard.getXRot();
        super.tick();
        target = guard.getTarget();
        if (target == null) return;
        guard.setXRot(pitch);
        lookAtBody(guard, target);
    }

    /** Turns the head to the middle of the target's body; a rider sits higher and may tilt further. */
    static void lookAtBody(Guard guard, LivingEntity target) {
        guard.getLookControl().setLookAt(target.getX(), aimY(target), target.getZ(), 30.0F, guard.isPassenger() ? MOUNTED_MAX_TILT : FOOT_MAX_TILT);
    }

    /** The middle of the target's body: it is hit whatever its height, and a lower or smaller one stays in reach. */
    static double aimY(LivingEntity target) {
        return target.getY() + target.getBbHeight() / 2.0;
    }

    private boolean ableToAttack() {
        return guard.getTarget() != null && guard.getMainHandItem().has(DataComponents.KINETIC_WEAPON);
    }

    private KineticWeapon weapon() {
        return guard.getMainHandItem().get(DataComponents.KINETIC_WEAPON);
    }

    /** Distance at which the charge starts: the spear must be past its delay before contact, also with a fast horse. */
    private double approachDistance() {
        KineticWeapon weapon = weapon();
        int delay = weapon == null ? 0 : weapon.delayTicks();
        double value = guard.getRootVehicle() instanceof LivingEntity mount ? mount.getAttributeValue(Attributes.MOVEMENT_SPEED) : 0.0;
        return MountedSpeedRules.approachDistance(approachMin, MountedSpeedRules.groundSpeed(value, MOUNTED_SPEED), delay);
    }

    /**
     * The mounted charge, modelled on vanilla's SpearUseGoal but at one speed: approach, ride through (spear lowered), ride
     * away, repeat. An enemy that gets to the horse before it is fast enough is jabbed first. Not the base tick: it multiplies the speed by 1.4 for any mount and aims at the eyes.
     */
    private void tickMounted(LivingEntity target) {
        if (mounted == null) return;
        double targetDistSqr = guard.distanceToSqr(target.getX(), target.getY(), target.getZ());
        // Yaw at once; the pitch is left to the look control (it turns the head at most MOUNTED_MAX_TILT up or down).
        float pitch = guard.getXRot();
        guard.lookAt(target, 30.0F, 30.0F);
        guard.setXRot(pitch);
        lookAtBody(guard, target);
        if (mounted.fleeingTime < 0 && stalledAt(target)) jabAndLeave(target);
        if (mounted.done) return;
        if (mounted.engageTime < 0) {
            double approach = approachDistance();
            if (targetDistSqr > approach * approach) {
                guard.getNavigation().moveTo(target, MOUNTED_SPEED);
                return;
            }
            KineticWeapon weapon = weapon();
            mounted.engageTime = Math.max(1, Goal.reducedTickDelay(weapon == null ? 0 : weapon.computeDamageUseDuration()));
            guard.startUsingItem(InteractionHand.MAIN_HAND);
        }
        if (mounted.engageTime > 0 && --mounted.engageTime == 0) {
            guard.stopUsingItem();
            double distance = Math.sqrt(targetDistSqr);
            mounted.awayPos = awayPos(target, Math.max(0.0, 9 + MOUNT_DISTANCE - distance), Math.max(1.0, 11 + MOUNT_DISTANCE - distance));
            mounted.fleeingTime = 1;
        }
        if (mounted.fleeingTime > 0 && ++mounted.fleeingTime > MAX_FLEEING_TIME) {
            mounted.done = true;
            return;
        }
        if (mounted.awayPos != null) {
            guard.getNavigation().moveTo(mounted.awayPos.x, mounted.awayPos.y, mounted.awayPos.z, MOUNTED_SPEED);
            if (guard.getNavigation().isDone()) {
                if (mounted.fleeingTime > 0) {
                    mounted.done = true;
                    return;
                }
                mounted.awayPos = null;
            }
        } else {
            guard.getNavigation().moveTo(target, MOUNTED_SPEED);
            if (targetDistSqr < inRangeSq || guard.getNavigation().isDone()) {
                double distance = Math.sqrt(targetDistSqr);
                mounted.awayPos = awayPos(target, 6 + MOUNT_DISTANCE - distance, 7 + MOUNT_DISTANCE - distance);
            }
        }
    }

    /**
     * Where to ride for the next charge: a random place away from the target. A guard on duty looks at a few more places,
     * also past the enemy, and takes the one closest to its zone: an enemy that runs after the horse would otherwise draw
     * the fight further and further away, until the guard has to break it off.
     */
    private @Nullable Vec3 awayPos(LivingEntity target, double min, double max) {
        Vec3 best = LandRandomPos.getPosAway(guard, min, max, 7, target.position());
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        if (zone == null) return best;
        double bestDistance = best == null ? Double.POSITIVE_INFINITY : zone.distance(BlockPos.containing(best));
        for (int i = 0; i < AWAY_CANDIDATES && bestDistance > 0; i++) {
            Vec3 pos = LandRandomPos.getPos(guard, RIDE_RANGE, 7);
            if (pos == null || pos.distanceToSqr(target.position()) < CHARGE_ROOM * CHARGE_ROOM) continue;
            double distance = zone.distance(BlockPos.containing(pos));
            if (distance < bestDistance) {
                best = pos;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** The enemy is at the horse, and the horse too slow (or the spear not lowered yet) for the charge to do damage. */
    private boolean stalledAt(LivingEntity target) {
        Vec3 to = target.position().subtract(guard.position()).multiply(1, 0, 1);
        if (!guard.isWithinMeleeAttackRange(target) && to.length() > TOO_CLOSE) return false;
        if (guard.wasRecentlyStabbed(target, HIT_MEMORY)) return false;
        KineticWeapon weapon = weapon();
        if (weapon == null || weapon.damageConditions().isEmpty() || to.lengthSqr() < 1.0E-6) return true;
        if (!guard.isUsingItem() || guard.getTicksUsingItem() < weapon.delayTicks()) return true;
        KineticWeapon.Condition c = weapon.damageConditions().get();
        Vec3 dir = to.normalize();
        return !SpearJab.reachesThreshold(dir.dot(KineticWeapon.getMotion(guard)), dir.dot(KineticWeapon.getMotion(target)), c.minSpeed(), c.minRelativeSpeed());
    }

    /** Jabs like a guard on foot, if the enemy is not too close even for that, and rides away for a proper charge. */
    private void jabAndLeave(LivingEntity target) {
        guard.stopUsingItem();
        if (guard.tickCount >= nextJab && guard.isWithinMeleeAttackRange(target) && guard.getSensing().hasLineOfSight(target)
                && guard.level() instanceof ServerLevel level) {
            nextJab = guard.tickCount + JAB_COOLDOWN;
            guard.swingForAttack(InteractionHand.MAIN_HAND);
            guard.doHurtTarget(level, target);
        }
        mounted.engageTime = 0;
        mounted.fleeingTime = 1;
        mounted.awayPos = awayPos(target, 9, 11);
        if (mounted.awayPos == null) mounted.done = true;
    }

    /** State of one mounted charge. */
    private static final class MountedCharge {
        int engageTime = -1;
        int fleeingTime = -1;
        Vec3 awayPos;
        boolean done;
    }
}
