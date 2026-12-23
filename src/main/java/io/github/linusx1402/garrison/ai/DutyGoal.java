package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * All movement of a guard on duty. It keeps running while the guard stands idle: holding MOVE is what stops the
 * base mod's village strolls, which make guards drift away.
 */
public final class DutyGoal extends Goal {
    private static final double STROLL_SPEED = 0.5;
    private static final double TRAVEL_SPEED = 0.7;
    /** Paths reach about 20 blocks (the guard's follow range); longer trips are walked in legs of this length. */
    private static final int LEG_LENGTH = 16;
    private static final int DIRECT_DISTANCE = 20;
    /** Closer to the goal than this, a failed path means waiting instead of trying a way around. */
    private static final int DETOUR_DISTANCE = 8;
    private static final int PATH_INTERVAL = 20;
    private static final int BACKOFF = 200;
    private static final int STROLL_RANGE = 10;
    private static final int VERTICAL_RANGE = 7;
    private static final int PATROL_ATTEMPTS = 3;
    private static final int AREA_ATTEMPTS = 2;
    private static final double POINT_REACH = 1.5;
    private static final int CHANGE_AREA_CHANCE = 6;
    private static final int UNREACHABLE_AREA_TICKS = 6000;
    /** A trip that gets no block closer for this long is given up, even while the guard keeps moving. */
    private static final int GIVE_UP_TICKS = 300;
    /** An area given up on is skipped this long: a jam clears sooner than a missing way. */
    private static final int JAMMED_AREA_TICKS = 1200;
    /** Pause after giving up, so the guard does not turn on the spot. */
    private static final int GIVE_UP_PAUSE = 40;

    private enum Kind { STROLL, RETURN, SPOT, AREA, PATROL }

    private record Trip(Kind kind, BlockPos goal, @Nullable AreaEntry area) {}

    private final Guard guard;
    private final Map<UUID, Long> unreachableAreas = new HashMap<>();
    private @Nullable DutyZone plan;
    private @Nullable Trip trip;
    /** Distance left when the current leg began; negative before the first leg. */
    private double legStart = -1;
    private boolean detour;
    /** Position in the zone's route cycle (see PatrolRoute.cycle), not a point index. */
    private int patrolStep;
    private int failures;
    private long pauseUntil;
    private long backoffUntil;
    private long nextPathAt;
    /** Closest the guard has come to the current trip's goal, and when. */
    private double bestLeft;
    private long bestAt;

    public DutyGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return guard.getTarget() == null && !guard.interacting && DutyState.of(guard).activeZone(guard) != null;
    }

    @Override
    public void start() {
        guard.getNavigation().stop();
        trip = null;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        trip = null;
    }

    @Override
    public void tick() {
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        if (zone == null) return;
        BlockPos here = guard.blockPosition();
        if (!zone.sameAs(plan)) startPlan(zone, here);
        long now = guard.level().getGameTime();
        if (trip == null) {
            if (now < backoffUntil || now < pauseUntil && zone.contains(here)) return;
            trip = nextTrip(zone, here, now);
            legStart = -1;
            bestLeft = Double.MAX_VALUE;
            bestAt = now;
            if (trip == null) return;
        }
        travel(trip, zone, here, now);
    }

    private void startPlan(DutyZone zone, BlockPos here) {
        guard.getNavigation().stop();
        plan = zone;
        trip = null;
        detour = false;
        failures = 0;
        pauseUntil = 0;
        backoffUntil = 0;
        unreachableAreas.clear();
        patrolStep = 0;
        if (zone.role() == GuardRole.PATROL) {
            List<BlockPos> points = zone.route().points();
            int[] cycle = zone.route().cycle();
            for (int step = 1; step < cycle.length; step++) {
                if (points.get(cycle[step]).distSqr(here) < points.get(cycle[patrolStep]).distSqr(here)) patrolStep = step;
            }
        }
    }

    private @Nullable Trip nextTrip(DutyZone zone, BlockPos here, long now) {
        return switch (zone.role()) {
            case HOME -> zone.contains(here) ? stroll(zone, now) : new Trip(Kind.RETURN, zone.anchor(), null);
            case AREA -> areaTrip(zone, here, now);
            case PATROL -> new Trip(Kind.PATROL, patrolPoint(zone), null);
            default -> atSpot(here, zone.anchor()) ? null : new Trip(Kind.SPOT, zone.anchor(), null);
        };
    }

    private @Nullable Trip areaTrip(DutyZone zone, BlockPos here, long now) {
        List<AreaEntry> areas = zone.territory().areas();
        if (!zone.contains(here)) {
            AreaEntry nearest = areas.stream().min(Comparator.comparingDouble(
                    a -> blocked(a, now) ? Double.MAX_VALUE : DutyZone.distance(a, here))).orElseThrow();
            return new Trip(Kind.AREA, groundPoint(nearest.area()), nearest);
        }
        if (areas.size() > 1 && guard.getRandom().nextInt(CHANGE_AREA_CHANCE) == 0) {
            List<AreaEntry> others = areas.stream()
                    .filter(a -> !blocked(a, now) && DutyZone.distance(a, here) > 0).toList();
            if (!others.isEmpty()) {
                AreaEntry next = others.get(guard.getRandom().nextInt(others.size()));
                return new Trip(Kind.AREA, groundPoint(next.area()), next);
            }
        }
        return stroll(zone, now);
    }

    private boolean blocked(AreaEntry area, long now) {
        return unreachableAreas.getOrDefault(area.id(), 0L) > now;
    }

    private @Nullable Trip stroll(DutyZone zone, long now) {
        RandomSource random = guard.getRandom();
        // Positions weighted negative infinity are never picked.
        Vec3 pos = LandRandomPos.getPos(guard, STROLL_RANGE, VERTICAL_RANGE,
                p -> zone.contains(p) ? random.nextDouble() : Double.NEGATIVE_INFINITY);
        if (pos != null) return new Trip(Kind.STROLL, BlockPos.containing(pos), null);
        pauseUntil = now + pauseAfter(Kind.STROLL);
        return null;
    }

    private void travel(Trip current, DutyZone zone, BlockPos here, long now) {
        if (arrived(current, zone, here)) {
            guard.getNavigation().stop();
            if (current.kind() == Kind.PATROL) nextPatrolPoint(zone);
            trip = null;
            detour = false;
            failures = 0;
            pauseUntil = now + pauseAfter(current.kind());
            return;
        }
        double distance = Math.sqrt(current.goal().distSqr(here));
        if (distance < bestLeft - 1) {
            bestLeft = distance;
            bestAt = now;
        } else if (now - bestAt > GIVE_UP_TICKS) {
            giveUp(current, zone, now);
            return;
        }
        // Ground navigation refuses to plan in mid-air; that is not a failed path.
        boolean canPath = guard.onGround() || guard.isInLiquid() || guard.isPassenger();
        if (!guard.getNavigation().isDone() || now < nextPathAt || !canPath) return;
        nextPathAt = now + PATH_INTERVAL;
        double left = Math.sqrt(current.goal().distSqr(here));
        boolean noProgress = legStart >= 0 && left > legStart - 1;
        if (noProgress || !startLeg(current, here, left)) fail(current, zone, here, now);
    }

    private boolean startLeg(Trip current, BlockPos here, double left) {
        BlockPos goal = current.goal();
        BlockPos step = null;
        legStart = left;
        if (detour) {
            detour = false;
            Vec3 side = DefaultRandomPos.getPosTowards(guard, LEG_LENGTH, VERTICAL_RANGE, Vec3.atBottomCenterOf(goal), Math.PI / 2);
            if (side != null) {
                step = BlockPos.containing(side);
                // The way around an obstacle may lead away from the goal first.
                legStart = Double.MAX_VALUE;
            }
        }
        if (step == null) step = left > DIRECT_DISTANCE ? towards(here, goal, LEG_LENGTH / left) : goal;
        PathNavigation navigation = guard.getNavigation();
        Path path = navigation.createPath(step, current.kind() == Kind.SPOT ? 0 : 1);
        boolean slow = current.kind() == Kind.STROLL || current.kind() == Kind.PATROL;
        return path != null && navigation.moveTo(path, slow ? STROLL_SPEED : TRAVEL_SPEED);
    }

    private static BlockPos towards(BlockPos from, BlockPos to, double part) {
        return BlockPos.containing(Mth.lerp(part, from.getX(), to.getX()) + 0.5,
                Mth.lerp(part, from.getY(), to.getY()), Mth.lerp(part, from.getZ(), to.getZ()) + 0.5);
    }

    private void fail(Trip failed, DutyZone zone, BlockPos here, long now) {
        guard.getNavigation().stop();
        trip = null;
        backoffUntil = now + BACKOFF;
        failures++;
        // Next to the goal the direct search already covered the surroundings; a detour would only lead the guard away.
        detour = !zone.contains(here) && Math.sqrt(failed.goal().distSqr(here)) > DETOUR_DISTANCE;
        if (failed.kind() == Kind.PATROL && failures >= PATROL_ATTEMPTS) {
            nextPatrolPoint(zone);
            failures = 0;
            detour = false;
        } else if (failed.area() != null && failures >= AREA_ATTEMPTS) {
            unreachableAreas.put(failed.area().id(), now + UNREACHABLE_AREA_TICKS);
            failures = 0;
        }
    }

    /**
     * Why: a path can stay alive without leading anywhere, for example two guards meeting in a doorway or a guard
     * wedged in a crowd. The navigation only frees a guard that stands still; this changes the destination instead.
     * Posts and homes have only one destination, so those guards wait and try again.
     */
    private void giveUp(Trip stuck, DutyZone zone, long now) {
        guard.getNavigation().stop();
        trip = null;
        detour = false;
        failures = 0;
        pauseUntil = now + GIVE_UP_PAUSE;
        switch (stuck.kind()) {
            case PATROL -> nextPatrolPoint(zone);
            case AREA -> {
                if (stuck.area() != null) unreachableAreas.put(stuck.area().id(), now + JAMMED_AREA_TICKS);
            }
            case STROLL -> {
                // The next trip picks another spot.
            }
            case RETURN, SPOT -> backoffUntil = now + BACKOFF;
        }
    }

    private BlockPos patrolPoint(DutyZone zone) {
        int[] cycle = zone.route().cycle();
        return zone.route().points().get(cycle[Math.min(patrolStep, cycle.length - 1)]);
    }

    private void nextPatrolPoint(DutyZone zone) {
        patrolStep = (patrolStep + 1) % zone.route().cycle().length;
    }

    private static boolean arrived(Trip trip, DutyZone zone, BlockPos here) {
        return switch (trip.kind()) {
            case STROLL -> DutyZone.horizontal(here, trip.goal()) <= POINT_REACH;
            case RETURN -> zone.contains(here);
            case SPOT -> atSpot(here, trip.goal());
            case AREA -> DutyZone.distance(trip.area(), here) <= 0;
            case PATROL -> DutyZone.horizontal(here, trip.goal()) <= POINT_REACH
                    && Math.abs(here.getY() - trip.goal().getY()) <= DutyZone.HEIGHT_TOLERANCE;
        };
    }

    private static boolean atSpot(BlockPos here, BlockPos spot) {
        return here.getX() == spot.getX() && here.getZ() == spot.getZ()
                && Math.abs(here.getY() - spot.getY()) <= DutyZone.HEIGHT_TOLERANCE;
    }

    private int pauseAfter(Kind kind) {
        return switch (kind) {
            case STROLL, AREA -> 60 + guard.getRandom().nextInt(160);
            case PATROL -> 40 + guard.getRandom().nextInt(40);
            case RETURN, SPOT -> 20;
        };
    }

    /** A random standing place in the area, or its centre when none is found or its chunks are not loaded. */
    private BlockPos groundPoint(Area area) {
        int[] b = area.bounds();
        RandomSource random = guard.getRandom();
        for (int attempt = 0; attempt < 10; attempt++) {
            int x = Mth.nextInt(random, b[0], b[3]);
            int z = Mth.nextInt(random, b[2], b[5]);
            if (!area.contains(x, b[1], z)) continue;
            LevelChunk chunk = guard.level().getChunkSource()
                    .getChunkNow(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
            if (chunk == null) continue;
            for (int y = b[4] + 1; y >= b[1]; y--) {
                BlockPos pos = new BlockPos(x, y, z);
                if (guard.getNavigation().isStableDestination(pos)
                        && chunk.getBlockState(pos).getCollisionShape(guard.level(), pos).isEmpty()) return pos;
            }
        }
        return new BlockPos((b[0] + b[3]) / 2, b[1], (b[2] + b[5]) / 2);
    }
}
