package io.github.linusx1402.garrison.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Bow guards on foot act like crossbow guards: they walk into range by navigation (the body faces the way they go), stand
 * still while they draw and shoot, and move only when the target is out of range or hidden, too close (straight back, facing
 * it) or a friend stands in the line of fire (one sidestep to a free spot). The base mod's goal strafed in a circle every tick.
 * A guard on a mount or on the back seat of one keeps the base behaviour, as its mount does the moving.
 */
public class GuardBowGoal extends Guard.GuardBowAttack {
    static final double WALK_SPEED = 1.0;
    static final int ATTACK_INTERVAL = 20;
    static final float RANGE = 15.0F;
    static final double TOO_CLOSE_SQR = 16.0;
    private static final int SIDESTEP_TICKS = 30;
    private static final int SIDESTEP_COOLDOWN = 60;

    private final Guard owner;
    private int seeTime;
    private int attackTime = -1;
    private int pathDelay;
    private int sidestepTicks;
    private int sidestepCooldown;

    public GuardBowGoal(Guard guard) {
        super(guard, WALK_SPEED, ATTACK_INTERVAL, RANGE);
        this.owner = guard;
    }

    @Override
    public void start() {
        super.start();
        seeTime = 0;
        attackTime = -1;
        pathDelay = 0;
        sidestepTicks = 0;
    }

    @Override
    public void stop() {
        super.stop();
        sidestepTicks = 0;
    }

    @Override
    public void tick() {
        if (owner.isPassenger()) {
            super.tick();
            return;
        }
        LivingEntity target = owner.getTarget();
        if (target == null || !target.isAlive()) return;
        double distSqr = owner.distanceToSqr(target);
        boolean sees = owner.getSensing().hasLineOfSight(target);
        if (sees != seeTime > 0) seeTime = 0;
        seeTime += sees ? 1 : -1;
        if (sidestepCooldown > 0) sidestepCooldown--;
        PathNavigation nav = owner.getNavigation();
        owner.getLookControl().setLookAt(target, 30.0F, 30.0F);
        boolean patrolling = owner.isPatrolling();
        boolean inRange = distSqr <= RANGE * RANGE && seeTime >= 5;
        boolean friendly = Guard.RangedCrossbowAttackPassiveGoal.friendlyInLineOfSight(owner);

        if (sidestepTicks > 0 && !nav.isDone() && !patrolling) {
            // Walking to a free spot: no drawing on the way, the body follows the path.
            sidestepTicks--;
            if (owner.isUsingItem()) owner.stopUsingItem();
            return;
        }
        sidestepTicks = 0;

        if (!patrolling && distSqr <= TOO_CLOSE_SQR) {
            nav.stop();
            owner.getMoveControl().strafe(owner.isUsingItem() ? -0.5F : -3.0F, 0.0F);
            owner.lookAt(target, 30.0F, 30.0F);
        } else if (inRange || patrolling) {
            if (!nav.isDone()) nav.stop();
            owner.lookAt(target, 30.0F, 30.0F);
        } else {
            // Out of range or out of sight: walk, facing the way it goes. The goal never turns the body here.
            if (owner.isUsingItem() && distSqr > RANGE * RANGE) owner.stopUsingItem();
            if (--pathDelay <= 0) {
                nav.moveTo(target, WALK_SPEED);
                pathDelay = 10 + owner.getRandom().nextInt(10);
            }
        }

        if (friendly) {
            if (owner.isUsingItem()) owner.stopUsingItem();
            if (inRange && !patrolling && sidestepCooldown <= 0) sidestep(target);
            return;
        }
        if (!inRange && distSqr > TOO_CLOSE_SQR) return;
        if (owner.isUsingItem()) {
            if (!sees && seeTime < -60) owner.stopUsingItem();
            else if (sees) {
                int pull = owner.getTicksUsingItem();
                if (pull >= 20) {
                    owner.stopUsingItem();
                    owner.performRangedAttack(target, BowItem.getPowerForTime(pull));
                    attackTime = ATTACK_INTERVAL;
                }
            }
        } else if (--attackTime <= 0 && seeTime >= -60) {
            owner.startUsingItem(ProjectileUtil.getWeaponHoldingHand(owner, item -> item instanceof BowItem));
        }
    }

    /** One step to the side by navigation, to a spot the guard can walk to; at most once a few seconds. */
    private void sidestep(LivingEntity target) {
        sidestepCooldown = SIDESTEP_COOLDOWN;
        Vec3 away = owner.position().subtract(target.position());
        double len = Math.sqrt(away.x * away.x + away.z * away.z);
        if (len < 1.0E-3) return;
        double px = -away.z / len;
        double pz = away.x / len;
        double side = owner.getRandom().nextBoolean() ? 1.0 : -1.0;
        for (double off : new double[] {3.0, 4.0, 5.0}) {
            for (double s : new double[] {side, -side}) {
                BlockPos spot = BlockPos.containing(owner.getX() + px * off * s, owner.getY(), owner.getZ() + pz * off * s);
                Path path = owner.getNavigation().createPath(spot, 0);
                if (path != null && path.canReach()) {
                    owner.getNavigation().moveTo(path, WALK_SPEED);
                    sidestepTicks = SIDESTEP_TICKS;
                    return;
                }
            }
        }
    }
}
