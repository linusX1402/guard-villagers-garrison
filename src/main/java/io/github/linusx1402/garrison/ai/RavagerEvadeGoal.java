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
    private static final int PATHS = 3;
    private static final int REPLAN_TICKS = 10;
    private static final int RETRY_TICKS = 20;
    /** This close to the safe gap is far enough. */
    private static final double SLACK = 0.25;
    private static final double SPEED = 1.0;
    /** A guard that is pushed this deep into the box (gap smaller than this) has to run again. */
    private static final double HOLD_GAP = RavagerRules.ROAR_RADIUS + 0.5;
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
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        Ravager r = ravager;
        // Once on the way it goes on to the end: the start condition would turn false again half way out.
        if (stuck || r == null || !r.isAlive() || !guard.isAlive() || RetreatState.of(guard).moves(guard)) return false;
        if (RavagerRules.mayReturn(phase(r))) return false;
        return !(left && DutyState.holdsRanged(guard) && gap(r) >= HOLD_GAP);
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
        guard.getNavigation().stop();
        ravager = null;
        path = null;
        left = false;
    }

    @Override
    public void tick() {
        Ravager r = ravager;
        if (r == null) return;
        double gap = gap(r);
        if (gap >= RavagerRules.safeGap() - SLACK || left && gap >= HOLD_GAP) {
            if (!left) guard.getNavigation().stop();
            left = true;
            return; // outside: stay put until the roar is over
        }
        left = false;
        if (guard.tickCount >= nextPlan) {
            nextPlan = guard.tickCount + REPLAN_TICKS;
            Path planned = plan(r);
            if (planned != null) {
                path = planned;
            } else if (path == null || path.isDone()) {
                stuck = true;
                retryAt = guard.tickCount + RETRY_TICKS;
                return;
            }
        }
        if (path != null && !path.isDone()) guard.getNavigation().moveTo(path, pace());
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

    /** A path to the nearest standable spot outside the roar box and its margin, inside the guard's zone. */
    private @Nullable Path plan(Ravager r) {
        double half = halfWidth();
        double radius = RavagerRules.safeGap() + r.getBbWidth() / 2 + half + 0.7 + (Mounts.ridesOwnMount(guard) ? 2 * half : 0); // a wide mount stops short of the end of its path
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < DIRECTIONS; i++) {
            double angle = i * Math.PI * 2 / DIRECTIONS;
            BlockPos pos = BlockPos.containing(r.getX() + Math.cos(angle) * radius, r.getY(), r.getZ() + Math.sin(angle) * radius);
            BlockPos fit = RetreatMove.fitSpot(guard, pos);
            if (fit == null) continue;
            if (zone != null && zone.distance(fit) > zone.chaseLimit() + ZONE_ROOM) continue;
            spots.add(fit);
        }
        spots.sort(Comparator.comparingDouble(p -> p.distSqr(guard.blockPosition())));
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
