package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.Footing;
import io.github.linusx1402.garrison.rules.SpearFootwork;
import io.github.linusx1402.garrison.rules.SpearJab;
import io.github.linusx1402.garrison.mixin.basemod.MoveControlAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * What a spear guard on foot does besides the base charge: ends it on contact, steps back facing the enemy and charges
 * again, or yields to the melee goal when it has no room. The phases come from {@link SpearFootwork}.
 */
final class SpearManeuver {
    /** Ticks after a spear hit during which it still counts as the contact that ends the charge. */
    private static final int HIT_WINDOW = 3;
    private static final float BACK_SPEED = 0.9F;
    /** The share of the top speed (rules/GuardSpeed) a guard backs off at. */
    private static final double BACK_SHARE = 0.9;

    private final Guard guard;
    private final SpearFootwork footwork = new SpearFootwork();
    private boolean engaged;
    private long yieldUntil;

    SpearManeuver(Guard guard) {
        this.guard = guard;
    }

    void reset() {
        footwork.reset();
        engaged = false;
    }

    /** True while the guard lets the melee goal work because it could not step back. */
    boolean yielding() {
        return guard.level().getGameTime() < yieldUntil;
    }

    /** The guard holds a shield up (or is raising it): blocking decides first, the spear goal yields its charge. */
    boolean blocking() {
        return guard.isUsingItem() && guard.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
    }

    /**
     * True when a jab (the melee goal) is better than starting a charge: the target is inside the spear's minimum reach or
     * in melee range, the guard blocks, or a charge could not reach the kinetic damage threshold. Judged from the speed the
     * guard can reach, never from its current velocity.
     */
    boolean jabBetter(LivingEntity target, double chargeModifier) {
        double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(guard.getEyePosition()));
        double near = guard.getAttackRangeWith(guard.getMainHandItem()).effectiveMinRange(guard);
        return SpearJab.jabInstead(distance, near, guard.isWithinMeleeAttackRange(target), blocking(),
                thresholdMet(target, chargeModifier));
    }

    private boolean thresholdMet(LivingEntity target, double chargeModifier) {
        KineticWeapon kinetic = guard.getMainHandItem().get(DataComponents.KINETIC_WEAPON);
        if (kinetic == null || kinetic.damageConditions().isEmpty()) return true;
        KineticWeapon.Condition c = kinetic.damageConditions().get();
        boolean slowGround = guard.isInWater() || guard.isInLava()
                || guard.level().getBlockState(guard.getBlockPosBelowThatAffectsMyMovement()).getBlock().getSpeedFactor() < 1.0F;
        double speed = SpearJab.chargeSpeed(guard.getAttributeValue(Attributes.MOVEMENT_SPEED),
                guard.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), chargeModifier, GarrisonConfig.GUARD_TOP_SPEED.get(), slowGround);
        Vec3 toTarget = target.position().subtract(guard.position()).multiply(1, 0, 1);
        double away = 0;
        if (toTarget.lengthSqr() > 1.0E-6) away = toTarget.normalize().dot(KineticWeapon.getMotion(target));
        double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(guard.getEyePosition()));
        double near = guard.getAttackRangeWith(guard.getMainHandItem()).effectiveMinRange(guard);
        return SpearJab.reachesThreshold(speed, away, c.minSpeed(), c.minRelativeSpeed())
                && SpearJab.enoughTime(distance, near, speed, away, SpearJab.setupTicks(kinetic.delayTicks()));
    }

    /**
     * Runs one tick for a guard on foot with a target.
     *
     * @param restartBase starts the base goal's charge afresh
     * @return true when this tick was used here and the base charge must not run
     */
    boolean tick(LivingEntity target, Runnable restartBase) {
        double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(guard.getEyePosition()));
        AttackRange range = guard.getAttackRangeWith(guard.getMainHandItem());
        double near = range.effectiveMinRange(guard);
        boolean hit = guard.wasRecentlyStabbed(target, HIT_WINDOW);
        SpearFootwork.Phase before = footwork.phase();
        SpearFootwork.Phase phase = footwork.tick(hit, distance, near, canBack(target));
        switch (phase) {
            case CHARGE -> {
                if (before != SpearFootwork.Phase.CHARGE) {
                    engaged = false;
                    restartBase.run();
                    return false;
                }
                boolean using = guard.isUsingItem();
                if (engaged && !using) {
                    // The charge ran out without contact; the base goal would now walk away with its back turned.
                    engaged = false;
                    guard.getNavigation().stop();
                    restartBase.run();
                } else if (using) {
                    engaged = true;
                }
                return false;
            }
            case BACK_OFF -> {
                engaged = false;
                guard.stopUsingItem();
                guard.getNavigation().stop();
                double lookY = GuardSpearGoal.aimY(target);
                guard.getLookControl().setLookAt(target.getX(), lookY, target.getZ(), 30.0F, 30.0F);
                // Backwards at the strafe speed, the body still facing the enemy.
                guard.getMoveControl().setWantedPosition(guard.getX(), guard.getY(), guard.getZ(), BACK_SPEED);
                guard.getMoveControl().strafe(-1.0F, 0.0F);
                // strafe() resets the modifier to 0.25; set it again at BACK_SHARE of the top speed.
                double base = guard.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
                double modifier = base > 0 ? BACK_SHARE * GarrisonConfig.GUARD_TOP_SPEED.get() / base : BACK_SPEED;
                ((MoveControlAccessor) guard.getMoveControl()).garrison$setSpeedModifier(modifier);
                return true;
            }
            default -> {
                // JAB: no room to charge; let the melee goal jab for a while.
                engaged = false;
                guard.stopUsingItem();
                guard.getNavigation().stop();
                yieldUntil = guard.level().getGameTime() + footwork.jabTicks();
                return true;
            }
        }
    }

    /** Free, safe floor for the next two blocks straight away from the target: no ledge, lava, fire or water. */
    private boolean canBack(LivingEntity target) {
        double dx = guard.getX() - target.getX();
        double dz = guard.getZ() - target.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) return false;
        dx /= len;
        dz /= len;
        for (int k = 1; k <= 2; k++) {
            BlockPos spot = BlockPos.containing(guard.getX() + dx * k, guard.getY() + 0.01, guard.getZ() + dz * k);
            if (!Footing.standable(guard.level(), spot)) return false;
            if (!guard.level().getFluidState(spot).isEmpty() || !guard.level().getFluidState(spot.above()).isEmpty()) return false;
        }
        return true;
    }
}
