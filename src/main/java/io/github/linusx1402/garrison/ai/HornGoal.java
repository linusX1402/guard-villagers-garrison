package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The goat horn in a serious fight: a guard with an enemy close by (or one that was just hit) first falls back about
 * {@link HornRules#FALL_BACK_DISTANCE} blocks, away from the enemies and inside its leash, then blows (the horn shows in its hand
 * when it comes from the pouch, through {@link MainHandMeal}) and after {@link HornRules#BLOW_TICKS} charges the same target again.
 * A guard that may not leave its spot blows where it stands; if somebody is within {@link HornRules#BLOW_CLEARANCE} when it is
 * time to blow, it fights on and tries again after {@link HornRules#RETRY_TICKS}.
 */
public final class HornGoal extends Goal {
    private enum Phase { FALL_BACK, BLOW }

    private final Guard guard;
    private Phase phase = Phase.BLOW;
    private long phaseStart;
    private @Nullable Vec3 spot;
    private boolean swapped;
    private int hurtAtBlow;

    public HornGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private @Nullable LivingEntity target() {
        UUID id = DutyState.of(guard).hornTarget();
        return id != null && guard.level() instanceof ServerLevel level && level.getEntity(id) instanceof LivingEntity e && e.isAlive() ? e : null;
    }

    private boolean active() {
        return DutyState.of(guard).hornTarget() != null && target() != null && guard.isAlive();
    }

    @Override
    public boolean canUse() {
        if (active()) return true;
        // In a fight that is already running: the guard looks at it now and then (only guards that carry a horn).
        return guard.level() instanceof ServerLevel level && HornRules.watchTick(guard.tickCount, guard.getId()) && GuardHorns.find(guard) != null
                && HornCall.watch(level, guard) && active();
    }

    @Override
    public boolean canContinueToUse() {
        if (!active() || RetreatState.isRetreating(guard)) return false;
        return phase == Phase.FALL_BACK || guard.getLastHurtByMobTimestamp() == hurtAtBlow;
    }

    private Mob mover() {
        return guard.getVehicle() instanceof Mob mount && Mounts.ridesOwnMount(guard) ? mount : guard;
    }

    /** May not leave its spot: a guard on a post, staying, or holding for a leader. */
    private boolean stationary() {
        GuardRole role = guard.getData(ModAttachments.GUARD_DUTY).role();
        return role == GuardRole.POST || role == GuardRole.STAY || role == GuardRole.CAMP_POST || DutyState.isHoldingForLeader(guard);
    }

    @Override
    public void start() {
        LivingEntity target = target();
        if (target == null || !(guard.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        // A crossbow guard in the middle of a reload would keep "using" it, and the horn would show for one tick only.
        guard.stopUsingItem();
        List<LivingEntity> enemies = HornCall.enemiesNear(level, guard, target, HornRules.FIGHT_RADIUS);
        boolean hurt = guard.getLastHurtByMob() != null && guard.tickCount - guard.getLastHurtByMobTimestamp() < HornRules.HURT_TICKS;
        spot = null;
        if (HornRules.needsFallBack(nearest(enemies), hurt) && !stationary()) spot = findSpot(level, target, enemies);
        if (spot == null) {
            blowOrGiveUp(level, target, enemies);
            return;
        }
        phase = Phase.FALL_BACK;
        phaseStart = now;
        mover().getNavigation().moveTo(spot.x, spot.y, spot.z, 1.2);
    }

    @Override
    public void tick() {
        LivingEntity target = target();
        if (target == null || !(guard.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (phase == Phase.FALL_BACK) {
            List<LivingEntity> enemies = HornCall.enemiesNear(level, guard, target, HornRules.FIGHT_RADIUS);
            boolean arrived = mover().getNavigation().isDone() || spot != null && mover().position().distanceToSqr(spot) < 2.5;
            if (now - phaseStart >= HornRules.FALL_BACK_TICKS || arrived || nearest(enemies) >= HornRules.FALL_BACK_DISTANCE) {
                blowOrGiveUp(level, target, enemies);
            } else if (now % 10 == 0 && spot != null) {
                mover().getNavigation().moveTo(spot.x, spot.y, spot.z, 1.2);
            }
            return;
        }
        mover().getNavigation().stop();
        guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
        DutyState state = DutyState.of(guard);
        if (now - phaseStart < HornRules.BLOW_TICKS) return;
        state.hornDone(target.getUUID(), now + 200);
        state.endHorn();
        giveBack();
        guard.setTarget(target);
    }

    @Override
    public void stop() {
        LivingEntity target = target();
        DutyState state = DutyState.of(guard);
        if (phase == Phase.FALL_BACK && state.hornTarget() != null && guard.level() instanceof ServerLevel level) {
            // Broken off on the way (a retreat, say): nothing was blown, so somebody else of the settlement may.
            state.pauseHorn(level.getGameTime() + HornRules.RETRY_TICKS);
            HornCall.refund(level, guard);
        }
        phase = Phase.BLOW;
        state.endHorn();
        giveBack();
        // Always back to the fight: whatever ended the blow, the guard has its target again.
        if (target != null && guard.getTarget() == null && guard.isAlive()) guard.setTarget(target);
    }

    /** At the place it stands or reached: blow if nobody is close, else fight on and try again later. */
    private void blowOrGiveUp(ServerLevel level, LivingEntity target, List<LivingEntity> enemies) {
        if (HornRules.mayBlowHere(nearest(enemies))) {
            beginBlow(level, target);
            return;
        }
        DutyState state = DutyState.of(guard);
        state.pauseHorn(level.getGameTime() + HornRules.RETRY_TICKS);
        state.endHorn();
        HornCall.refund(level, guard);
        guard.setTarget(target);
    }

    private void beginBlow(ServerLevel level, LivingEntity target) {
        phase = Phase.BLOW;
        phaseStart = level.getGameTime();
        mover().getNavigation().stop();
        DutyState.of(guard).beginHornBlow(phaseStart);
        hurtAtBlow = guard.getLastHurtByMobTimestamp();
        int slot = GuardHorns.storeSlot(guard);
        // Only the safe swap of the meals: the weapon is saved while the horn is in the hand, and given back at the end.
        swapped = slot >= 0 && !MainHandMeal.isEating(guard) && MainHandMeal.begin(guard, slot);
        ItemStack horn = swapped ? guard.getMainHandItem() : GuardHorns.find(guard);
        HornCall.blow(level, guard, target, horn);
    }

    private double nearest(List<LivingEntity> enemies) {
        double best = Double.MAX_VALUE;
        for (LivingEntity e : enemies) best = Math.min(best, e.distanceTo(guard));
        return best;
    }

    /** A spot about {@link HornRules#FALL_BACK_DISTANCE} away from the enemies, inside the leash, nearest to a friend; null if none. */
    private @Nullable Vec3 findSpot(ServerLevel level, LivingEntity target, List<LivingEntity> enemies) {
        if (!(mover() instanceof PathfinderMob mob)) return null;
        Vec3 centre = Vec3.ZERO;
        int n = 0;
        for (LivingEntity e : enemies) {
            if (e.distanceTo(guard) > HornRules.FIGHT_RADIUS) continue;
            centre = centre.add(e.position());
            n++;
        }
        centre = n == 0 ? target.position() : centre.scale(1.0 / n);
        DutyState state = DutyState.of(guard);
        DutyZone zone = state.activeZone(guard);
        double here = zone == null ? 0 : zone.distance(guard.blockPosition());
        Vec3 best = null;
        double bestScore = Double.MAX_VALUE;
        List<Guard> friends = level.getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(32), g -> g != guard && g.isAlive());
        Vec3 away = guard.position().subtract(centre).multiply(1, 0, 1);
        if (away.lengthSqr() < 1.0E-4) away = new Vec3(1, 0, 0);
        away = away.normalize();
        for (double turn : new double[] {0, 0.6, -0.6, 1.2, -1.2}) {
            Vec3 dir = away.yRot((float) turn);
            Vec3 want = guard.position().add(dir.scale(HornRules.FALL_BACK_DISTANCE));
            net.minecraft.core.BlockPos ground = groundAt(level, net.minecraft.core.BlockPos.containing(want.x, guard.getY(), want.z));
            if (ground == null) continue;
            // Never out of the leash: not farther from the zone than the guard already is.
            if (zone != null && zone.distance(ground) > Math.max(0, here)) continue;
            net.minecraft.world.level.pathfinder.Path path = mob.getNavigation().createPath(ground, 0);
            if (path == null || !path.canReach()) continue;
            Vec3 pos = Vec3.atBottomCenterOf(ground);
            double score = friends.stream().mapToDouble(g -> g.position().distanceToSqr(pos)).min().orElse(0);
            if (score < bestScore) {
                bestScore = score;
                best = pos;
            }
        }
        return best;
    }

    /** A standable block near {@code near} (a few blocks up or down), or null. */
    private static net.minecraft.core.BlockPos groundAt(ServerLevel level, net.minecraft.core.BlockPos near) {
        for (int dy : new int[] {0, -1, 1, -2, 2}) {
            net.minecraft.core.BlockPos p = near.above(dy);
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                    && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) return p;
        }
        return null;
    }

    private void giveBack() {
        if (swapped) MainHandMeal.end(guard);
        swapped = false;
    }
}
