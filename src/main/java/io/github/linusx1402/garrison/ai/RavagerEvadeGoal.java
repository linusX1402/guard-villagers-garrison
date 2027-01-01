package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.GuardSpeed;
import io.github.linusx1402.garrison.rules.MountedSpeedRules;
import io.github.linusx1402.garrison.rules.RavagerRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Gets a guard (on foot, or its mount with it) out of the roar box of a stunned ravager before the roar fires, and keeps it
 * outside until the roar is over. Timing and distances come from {@link RavagerRules}; the guard attacks the stunned ravager
 * until it has just enough time left to leave.
 *
 * <p>Priority 1, the same as the retreat: a running retreat is never replaced, and this goal gives way to a moving retreat
 * (see {@link #canContinueToUse}). It sits above the chases (2, 3), duty (3) and the follow goals (4), which resume when it ends.
 * The leash goal claims no flags and only drops targets, so it does not fight this one. Guards that shoot end the goal as soon
 * as they are out of the box and keep shooting; the others hold their spot until the roar is over.
 */
public final class RavagerEvadeGoal extends Goal {
    private static final double SEARCH_RADIUS = RavagerRules.safeGap() + 14;
    private static final int DIRECTIONS = 16;
    private static final int PATHS = 4;
    /** Another guard this close to a spot (or in its way) makes the spot worth this many squared blocks of extra way. */
    private static final double CROWD_PENALTY = 64;
    private static final double CROWD_RADIUS = 2.5;
    private static final int REPLAN_TICKS = 10;
    private static final int RETRY_TICKS = 20;
    /** This close to the safe gap is far enough. */
    private static final double SLACK = 0.25;
    private static final double SPEED = 1.0;
    /** A guard that is pushed this deep into the box (gap smaller than this) has to run again. */
    private static final double HOLD_GAP = RavagerRules.ROAR_RADIUS + RavagerRules.HOLD_MARGIN;
    /** Blocks beyond its zone's chase limit a guard may flee, as in {@link MountedKeepDistanceGoal}. */
    private static final double ZONE_ROOM = 8;
    /** A mount pushed off from a stand and in a curve makes only this share of its full pace (measured on a camel). */
    private static final double MOUNT_SHARE = 0.6;
    /** What a mount needs to turn round before it gets away. */
    private static final double TURN_TICKS = 8;
    /** Path length against straight distance. */
    private static final double DETOUR = 1.3;

    private final Guard guard;
    private @Nullable Ravager ravager;
    private @Nullable Path path;
    private boolean left;
    private int nextPlan;
    /** No way out was found: the guard fights on and looks again at this tick. */
    private boolean stuck;
    /** No way out, but a shield: the guard faces the ravager behind it. */
    private boolean cornered;
    private int retryAt;

    public RavagerEvadeGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** True while this guard's evade goal runs; goals that steer the navigation themselves stay out of its way. */
    public static boolean isEvading(Guard guard) {
        return guard.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.isRunning() && w.getGoal() instanceof RavagerEvadeGoal);
    }

    @Override
    public boolean canUse() {
        if (!guard.isAlive() || guard.interacting || RetreatState.of(guard).moves(guard)) return false;
        if (guard.tickCount < retryAt || guard.isPassenger() && !Mounts.ridesOwnMount(guard)) return false;
        Ravager found = threat();
        if (found == null) return false;
        ravager = found;
        left = false;
        path = null;
        nextPlan = 0;
        stuck = false;
        cornered = false;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        Ravager r = ravager;
        // Once on the way it goes on to the end: the start condition would turn false again half way out.
        if (stuck || r == null || !r.isAlive() || !guard.isAlive() || RetreatState.of(guard).moves(guard)) return false;
        if (RavagerRules.mayReturn(phase(r))) {
            // This roar is over; another ravager's may still be coming, and nobody walks back into that.
            Ravager other = nextPending(r);
            if (other == null) return false;
            ravager = other;
            left = false;
            nextPlan = 0;
        }
        return !(left && DutyState.holdsRanged(guard) && outsideNow(HOLD_GAP));
    }

    /** True for a guard that looked for a way out just now, found none and has no shield to hide behind. */
    public static boolean foundNoWayOut(Guard guard) {
        return guard.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof RavagerEvadeGoal g && g.stuck && guard.tickCount <= g.retryAt + 2);
    }

    /** True while this guard has no way out and holds its shield up against the roar; the shield goal keeps it raised. */
    public static boolean isCornered(Guard guard) {
        return guard.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.isRunning() && w.getGoal() instanceof RavagerEvadeGoal g && g.cornered);
    }

    @Override
    public boolean isInterruptable() {
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        if (blocking()) guard.stopUsingItem();
    }

    @Override
    public void stop() {
        if (cornered) guard.stopUsingItem();
        cornered = false;
        guard.getNavigation().stop();
        ravager = null;
        path = null;
        left = false;
    }

    @Override
    public void tick() {
        Ravager r = ravager;
        if (r == null) return;
        if (outsideNow(RavagerRules.safeGap() - SLACK) || left && outsideNow(HOLD_GAP)) {
            if (!left) guard.getNavigation().stop();
            left = true;
            cornered = false;
            return; // outside: stay put until the roar is over
        }
        left = false;
        if (guard.tickCount >= nextPlan) {
            nextPlan = guard.tickCount + REPLAN_TICKS;
            Path planned = plan(r);
            if (planned != null) {
                path = planned;
                cornered = false;
            } else if (path == null || path.isDone()) {
                if (!hasShield()) {
                    stuck = true;
                    retryAt = guard.tickCount + RETRY_TICKS;
                    return;
                }
                cornered = true;
            }
        }
        if (cornered && (path == null || path.isDone())) {
            guard.getNavigation().stop();
            guard.getLookControl().setLookAt(r, 30.0F, 30.0F);
            if (!guard.isUsingItem() && guard.shieldCoolDown <= 0) guard.startUsingItem(InteractionHand.OFF_HAND);
            return;
        }
        if (path != null && !path.isDone()) guard.getNavigation().moveTo(path, pace());
    }

    private boolean hasShield() {
        return guard.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) && guard.shieldCoolDown <= 0;
    }

    /** Ravagers near the guard whose roar is still to come. */
    private List<Ravager> pending() {
        List<Ravager> list = new ArrayList<>();
        for (Ravager p : guard.level().getEntitiesOfClass(Ravager.class, guard.getBoundingBox().inflate(SEARCH_RADIUS, 6, SEARCH_RADIUS), Ravager::isAlive)) {
            if (!RavagerRules.mayReturn(phase(p))) list.add(p);
        }
        return list;
    }

    /** Another ravager whose roar is still to come and reaches the guard's spot, the one closest to firing. */
    private @Nullable Ravager nextPending(Ravager done) {
        Ravager best = null;
        int bestTicks = Integer.MAX_VALUE;
        for (Ravager p : pending()) {
            if (p == done || gap(p) >= RavagerRules.safeGap() - SLACK || heightGap(p) >= RavagerRules.ROAR_RADIUS) continue;
            int ticks = RavagerRules.ticksToRoar(p.getAttackTick(), p.getStunnedTick(), p.getRoarTick());
            if (ticks < bestTicks) {
                bestTicks = ticks;
                best = p;
            }
        }
        return best;
    }

    /** The guard stands at least {@code need} blocks outside the roar box of every ravager that is yet to roar. */
    private boolean outsideNow(double need) {
        for (Ravager p : pending()) {
            if (gap(p) < need && heightGap(p) < RavagerRules.ROAR_RADIUS) return false;
        }
        return true;
    }

    private boolean outsideAt(Vec3 pos, double need, List<Ravager> pend) {
        for (Ravager p : pend) {
            if (gapAt(p, pos, halfWidth()) < need) return false;
        }
        return true;
    }

    private @Nullable Ravager threat() {
        Ravager best = null;
        int bestTicks = Integer.MAX_VALUE;
        for (Ravager r : guard.level().getEntitiesOfClass(Ravager.class, guard.getBoundingBox().inflate(SEARCH_RADIUS, 6, SEARCH_RADIUS), Ravager::isAlive)) {
            if (!mustLeave(r)) continue;
            int ticks = RavagerRules.ticksToRoar(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick());
            if (ticks < bestTicks) {
                bestTicks = ticks;
                best = r;
            }
        }
        return best;
    }

    private boolean mustLeave(Ravager r) {
        RavagerRules.Phase phase = phase(r);
        int ticks = RavagerRules.ticksToRoar(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick());
        double gap = gap(r);
        if (gap >= RavagerRules.safeGap() - SLACK || heightGap(r) >= RavagerRules.ROAR_RADIUS) return false;
        return RavagerRules.mustLeave(phase, ticks, gap, RavagerRules.travelTicks(gap, speed()) * DETOUR + (Mounts.ridesOwnMount(guard) ? TURN_TICKS : 0));
    }

    private static RavagerRules.Phase phase(Ravager r) {
        return RavagerRules.phase(r.getAttackTick(), r.getStunnedTick(), r.getRoarTick());
    }

    /** The goal's speed modifier; a camel needs its own to run. */
    private double pace() {
        return Camels.chargeModifier(guard).orElse(SPEED);
    }

    /** Blocks per tick the guard (or the mount under it) really covers: a mob's pace grows with the square of its speed value. */
    private double speed() {
        double perSecond;
        if (Mounts.ridesOwnMount(guard) && guard.getVehicle() instanceof LivingEntity mount) {
            perSecond = MountedSpeedRules.groundSpeed(mount.getAttributeValue(Attributes.MOVEMENT_SPEED), pace()) * MOUNT_SHARE;
        } else {
            double modifier = GuardSpeed.limit(SPEED, guard.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), GarrisonConfig.GUARD_TOP_SPEED.get(), false, blocking());
            perSecond = MountedSpeedRules.groundSpeed(guard.getAttributeValue(Attributes.MOVEMENT_SPEED), modifier);
        }
        return Math.min(MountedSpeedRules.TOP_SPEED, perSecond) / 20.0;
    }

    /** How far above or below the ravager the guard stands; the roar reaches no farther up than sideways. */
    private double heightGap(Ravager r) {
        return Math.max(guard.getBoundingBox().minY - r.getBoundingBox().maxY, r.getBoundingBox().minY - guard.getBoundingBox().maxY);
    }

    private boolean blocking() {
        return guard.isUsingItem() && guard.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
    }

    private double gap(Ravager r) {
        return gapAt(r, guard.position(), halfWidth());
    }

    private static double gapAt(Ravager r, Vec3 pos, double guardHalf) {
        return RavagerRules.gap(pos.x - r.getX(), pos.z - r.getZ(), r.getBbWidth() / 2, guardHalf);
    }

    private double halfWidth() {
        double width = guard.getBbWidth();
        if (Mounts.ridesOwnMount(guard) && guard.getVehicle() != null) width = Math.max(width, guard.getVehicle().getBbWidth());
        return width / 2;
    }

    private static double crowd(BlockPos spot, List<Guard> others) {
        double sum = 0;
        for (Guard g : others) {
            if (g.distanceToSqr(Vec3.atBottomCenterOf(spot)) <= CROWD_RADIUS * CROWD_RADIUS) sum += CROWD_PENALTY;
        }
        return sum;
    }

    /** A path to the nearest standable spot outside the roar box and its margin, inside the guard's zone. */
    private @Nullable Path plan(Ravager r) {
        double half = halfWidth();
        // The gap is measured per axis (the roar box is a box), so the spots lie on a square around the ravager, not on a circle.
        double axis = RavagerRules.safeGap() + r.getBbWidth() / 2 + half + 0.7 + (Mounts.ridesOwnMount(guard) ? 2 * half : 0); // a wide mount stops short of the end of its path
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        List<Ravager> pend = pending();
        List<Guard> others = guard.level().getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(SEARCH_RADIUS, 4, SEARCH_RADIUS), g -> g != guard && g.isAlive());
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < DIRECTIONS; i++) {
            double angle = i * Math.PI * 2 / DIRECTIONS;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double scale = axis / Math.max(Math.abs(cos), Math.abs(sin));
            BlockPos pos = BlockPos.containing(r.getX() + cos * scale, r.getY(), r.getZ() + sin * scale);
            BlockPos fit = RetreatMove.fitSpot(guard, pos);
            if (fit == null) continue;
            if (zone != null && zone.distance(fit) > zone.chaseLimit() + ZONE_ROOM) continue;
            if (!outsideAt(Vec3.atBottomCenterOf(fit), RavagerRules.ROAR_RADIUS + 1, pend)) continue;
            spots.add(fit);
        }
        // Nearest first, but a spot near a comrade counts as farther: the guards spread over the directions instead of queueing.
        spots.sort(Comparator.comparingDouble(p -> p.distSqr(guard.blockPosition()) + crowd(p, others)));
        for (BlockPos spot : spots.subList(0, Math.min(PATHS, spots.size()))) {
            Path candidate = guard.getNavigation().createPath(spot, 0);
            if (candidate == null || candidate.getEndNode() == null) continue;
            Vec3 end = Vec3.atBottomCenterOf(candidate.getEndNode().asBlockPos());
            // A search that stops short is fine as long as its end is outside the box too.
            if (candidate.canReach() || gapAt(r, end, half) >= RavagerRules.ROAR_RADIUS) return candidate;
        }
        return null;
    }
}
