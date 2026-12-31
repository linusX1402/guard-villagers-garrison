package io.github.linusx1402.garrison.ai;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import io.github.linusx1402.garrison.rules.RavagerRules;
import io.github.linusx1402.garrison.rules.ShieldRule;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.configuration.GuardConfig;

/**
 * Per-guard world scan feeding {@link ShieldRule}: who is a ranged threat, is a shot coming. Owned by the guard's
 * {@code RaiseShieldGoal} (no saved data). Scans are throttled: other shooters every 10 ticks, projectiles every 2.
 */
public final class ShieldWatch {
    private static final double RANGE = 16.0;
    private static final double HIT_RADIUS = 1.5;

    private long holdUntil;
    private long nextShooterScan;
    private long nextProjectileScan;
    private Mob otherShooter;
    private boolean otherAttacker;
    private Entity incoming;
    private Entity lookAt;
    private int lastAttackTick;
    private boolean blockedBite;

    /** @return null to leave the base mod's decision, else whether the shield should be up. */
    public Boolean evaluate(Guard guard) {
        if (!meleeWithShield(guard)) return null;
        long now = guard.level().getGameTime();
        LivingEntity target = guard.getTarget();
        if (target == null || !target.isAlive()) {
            holdUntil = 0;
            otherShooter = null;
            incoming = null;
            return null;
        }
        if (now >= nextShooterScan) {
            nextShooterScan = now + 10;
            otherShooter = nearestOtherShooter(guard, target);
            otherAttacker = hasOtherAttacker(guard, target);
        } else if (otherShooter != null && (!otherShooter.isAlive() || otherShooter.getTarget() != guard)) {
            otherShooter = null;
        }
        if (now >= nextProjectileScan) {
            nextProjectileScan = now + 2;
            incoming = incomingProjectile(guard, target);
        } else if (incoming != null && !incoming.isAlive()) {
            incoming = null;
        }
        boolean targetWitch = isWitch(target);
        boolean targetRanged = isRangedUser(target) && !targetWitch;
        boolean ranged = targetRanged || otherShooter != null || incoming != null;
        Entity drawer = null;
        if (targetRanged && drawing(guard, target)) drawer = target;
        else if (otherShooter != null && drawing(guard, otherShooter)) drawer = otherShooter;
        boolean shot = drawer != null || incoming != null;
        if (!shot && target instanceof Ravager ravager) {
            Boolean verdict = ravagerVerdict(guard, ravager);
            if (verdict != null) {
                if (verdict) swapSpearForShield(guard);
                return verdict;
            }
        } else {
            lastAttackTick = 0;
            blockedBite = false;
        }
        ShieldRule.Step step = ShieldRule.decide(ranged, guard.shieldCoolDown > 0, shot, now, holdUntil);
        holdUntil = step.holdUntil();
        if (shot) lookAt = drawer != null ? drawer : incoming;
        if (step.verdict() == ShieldRule.Verdict.DEFER) {
            boolean blast = target instanceof Creeper;
            boolean down = ShieldRule.shieldDownVsWitch(targetWitch, otherAttacker)
                    || ShieldRule.shieldDownForCharge(chargesOnFoot(guard), blast, GuardConfig.COMMON.GuardRaiseShield.get());
            return down ? Boolean.FALSE : null;
        }
        boolean raise = step.verdict() == ShieldRule.Verdict.RAISE;
        boolean strike = guard.distanceTo(target) <= ShieldRule.STRIKE_RANGE;
        if (ShieldRule.faceThreat(raise, strike) && lookAt != null && lookAt.isAlive()) {
            guard.getLookControl().setLookAt(lookAt, 30.0F, 30.0F);
        }
        if (raise) swapSpearForShield(guard);
        return raise;
    }

    /**
     * Against a ravager: shield up while it can bite, down to strike once it is stunned, after the roar, or right after a
     * blocked bite. Null (the base mod decides) while it is out of reach and nothing special happens.
     */
    private Boolean ravagerVerdict(Guard guard, Ravager ravager) {
        int attack = ravager.getAttackTick();
        RavagerRules.Phase phase = RavagerRules.phase(attack, ravager.getStunnedTick(), ravager.getRoarTick());
        if (attack > lastAttackTick) blockedBite = guard.isBlocking(); // a new bite: did it land on the shield?
        lastAttackTick = attack;
        if (attack == 0) blockedBite = false;
        double distance = guard.distanceTo(ravager);
        if (RavagerRules.strikeNow(phase, blockedBite)) return Boolean.FALSE;
        if (RavagerRules.shieldUp(phase, distance)) {
            if (distance > ShieldRule.STRIKE_RANGE) guard.getLookControl().setLookAt(ravager, 30.0F, 30.0F);
            return Boolean.TRUE;
        }
        return null;
    }

    /**
     * A lowered spear is an item in use, and vanilla ignores a second startUsingItem: without this the shield of a
     * charging guard never went up. Only for shots; the base mod's close-range rule must not end every charge.
     */
    private static void swapSpearForShield(Guard guard) {
        if (guard.isPassenger() || !guard.isUsingItem() || !guard.getUseItem().has(DataComponents.KINETIC_WEAPON)) return;
        if (!guard.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) return;
        guard.stopUsingItem();
        guard.startUsingItem(InteractionHand.OFF_HAND);
    }

    private static boolean chargesOnFoot(Guard guard) {
        return !guard.isPassenger() && guard.getMainHandItem().has(DataComponents.KINETIC_WEAPON);
    }

    private static boolean meleeWithShield(Guard guard) {
        ItemStack main = guard.getMainHandItem();
        if (main.isEmpty()) return false;
        return !(main.getItem() instanceof BowItem) && !(main.getItem() instanceof CrossbowItem);
    }

    private static boolean hasOtherAttacker(Guard guard, LivingEntity target) {
        return !guard.level().getEntitiesOfClass(Mob.class, guard.getBoundingBox().inflate(RANGE),
                m -> m != target && !isWitch(m) && m.isAlive() && m.getTarget() == guard).isEmpty();
    }

    private static Mob nearestOtherShooter(Guard guard, LivingEntity target) {
        List<Mob> mobs = guard.level().getEntitiesOfClass(Mob.class, guard.getBoundingBox().inflate(RANGE),
                m -> m != target && !isWitch(m) && m.isAlive() && m.getTarget() == guard && isRangedUser(m));
        Mob best = null;
        double bestDist = Double.MAX_VALUE;
        for (Mob m : mobs) {
            double d = m.distanceToSqr(guard);
            if (d < bestDist) {
                bestDist = d;
                best = m;
            }
        }
        return best;
    }

    private static Entity incomingProjectile(Guard guard, LivingEntity target) {
        Vec3 c = guard.position().add(0, guard.getBbHeight() * 0.5, 0);
        List<Projectile> shots = guard.level().getEntitiesOfClass(Projectile.class, guard.getBoundingBox().inflate(RANGE),
                p -> !p.isRemoved() && !isWitch(p.getOwner()) && !isAlly(p.getOwner(), guard, target));
        for (Projectile p : shots) {
            Vec3 pos = p.position();
            Vec3 v = p.getDeltaMovement();
            if (ShieldRule.arrives(pos.x, pos.y, pos.z, v.x, v.y, v.z, c.x, c.y, c.z, HIT_RADIUS, ShieldRule.LOOKAHEAD_TICKS)) {
                return p;
            }
        }
        return null;
    }

    private static boolean isAlly(Entity owner, Guard guard, LivingEntity target) {
        if (owner == null) return false;
        if (owner == guard || owner instanceof Guard || owner instanceof AbstractVillager || owner instanceof IronGolem) return true;
        return owner instanceof Player && owner != target;
    }

    private static boolean isWitch(Entity e) {
        return e != null && ShieldRule.ignoresAttacker(e.getType() == EntityTypes.WITCH);
    }

    public static boolean isRangedUser(LivingEntity e) {
        if (e instanceof RangedAttackMob) return true;
        return isShooterItem(e.getMainHandItem()) || isShooterItem(e.getOffhandItem());
    }

    private static boolean isShooterItem(ItemStack s) {
        return s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem || s.getItem() instanceof TridentItem;
    }

    /** Drawing a bow or trident, or holding a charged crossbow, in sight and in range. */
    private static boolean drawing(Guard guard, LivingEntity shooter) {
        if (guard.distanceToSqr(shooter) > RANGE * RANGE) return false;
        boolean ready = false;
        if (shooter.isUsingItem()) {
            ItemStack use = shooter.getUseItem();
            ready = use.getItem() instanceof BowItem || use.getItem() instanceof TridentItem || use.getItem() instanceof CrossbowItem;
        }
        if (!ready) {
            ItemStack main = shooter.getMainHandItem();
            ready = main.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(main);
        }
        return ready && guard.hasLineOfSight(shooter);
    }
}
