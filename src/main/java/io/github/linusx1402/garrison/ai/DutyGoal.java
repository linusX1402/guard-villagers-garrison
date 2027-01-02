package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.Rideable;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.rules.Footing;
import io.github.linusx1402.garrison.rules.WaterRoute;
import net.minecraft.tags.FluidTags;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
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
    private static final double TRAVEL_SPEED = 0.6;
    /** Paths reach about 20 blocks (the guard's follow range); longer trips are walked in legs of this length. */
    private static final int LEG_LENGTH = 16;
    private static final int DIRECT_DISTANCE = 20;
    /** Closer to the goal than this, a failed path means waiting instead of trying a way around. */
    private static final int DETOUR_DISTANCE = 8;
    private static final int BACKOFF = 200;
    /** Pause before a stroll or claim trip picks another spot after its path would have swum. */
    private static final int WET_PAUSE = 20;
    /** Failed path searches after which a help trip is dropped together with its call. */
    private static final int HELP_ATTEMPTS = 2;
    /** A help trip re-aims at the moving threat at most this often. */
    private static final int HELP_REAIM_TICKS = 40;
    private static final int STROLL_RANGE = 10;
    private static final int VERTICAL_RANGE = 7;
    private static final int PATROL_ATTEMPTS = 3;
    private static final int AREA_ATTEMPTS = 2;
    private static final double POINT_REACH = 1.5;
    /** A long trip aims at a random block of a claimed chunk, which may be a roof: anywhere near it counts as arrived. */
    private static final double CLAIM_REACH = 3.0;
    private static final int CLAIM_ATTEMPTS = 10;
    /** Blocks around a guard searched for other guards of its settlement when a trip is chosen. */
    private static final int SPREAD_RANGE = 160;
    /** A horse is two blocks wide and stops up to a block short, so its rider counts as arrived a little earlier. */
    private static final double MOUNTED_POINT_REACH = 2.0;
    private static final int CHANGE_AREA_CHANCE = 6;
    private static final int UNREACHABLE_AREA_TICKS = 6000;
    /** A trip that gets no block closer for this long is given up, even while the guard keeps moving. */
    private static final int GIVE_UP_TICKS = 300;
    /** An area given up on is skipped this long: a jam clears sooner than a missing way. */
    private static final int JAMMED_AREA_TICKS = 1200;
    /** Pause after giving up, so the guard does not turn on the spot. */
    private static final int GIVE_UP_PAUSE = 40;

    /** Per level, server thread only: all levels tick on the server thread. */
    private static final Map<ResourceKey<Level>, PathSchedule.Budget> BUDGETS = new HashMap<>();

    private enum Kind { STROLL, RETURN, SPOT, AREA, PATROL, HELP, CLAIM }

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
    /** Set by startLeg: the path it found was dropped because a roaming trip would swim. */
    private boolean tooWet;
    private long backoffUntil;
    /** When this guard may run its next path search. */
    private final PathSchedule.Turn turn = new PathSchedule.Turn();
    /** Closest the guard has come to the current trip's goal, and when. */
    private double bestLeft;
    private long bestAt;
    /** Path searches, failed paths and given-up trips of this goal; read by tests. */
    private int searches;
    private int fails;
    private int giveUps;
    /** Game time of the last re-aim of a help trip at the moving threat. */
    private long helpAimedAt;
    /** The call the help trip last ran for; a new one ignores the wait left over from earlier failures. */
    private @Nullable HelpCall helpSeen;

    public DutyGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return guard.getTarget() == null && !guard.interacting
                && (!guard.isPassenger() || Mounts.ridesOwnMount(guard))
                && DutyState.of(guard).activeZone(guard) != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        guard.getNavigation().stop();
        trip = null;
        turn.reset();
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        trip = null;
        turn.reset();
    }

    @Override
    public void tick() {
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        if (zone == null) return;
        BlockPos here = guard.blockPosition();
        if (!zone.sameAs(plan)) startPlan(zone, here);
        long now = guard.level().getGameTime();
        // Standing in the zone counts as reaching it; a patrol guard only counts when it reaches a point.
        if (zone.role() != GuardRole.PATROL && zone.contains(here)) DutyState.of(guard).targetReached();
        if (helpTick(zone, here, now)) return;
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

    /**
     * Runs the trip to a call for help; true when it took this tick. A new call interrupts a stroll, area or return trip
     * and any pause at once. The trip aims at the threat's current position (re-aimed every {@link #HELP_REAIM_TICKS}),
     * and the call ends when the threat gets farther than the help range plus the arrive distance from where the guard
     * answered.
     */
    private boolean helpTick(DutyZone zone, BlockPos here, long now) {
        DutyState state = DutyState.of(guard);
        HelpCall call = state.isStuck() ? null : state.help(guard);
        if (call == null || !(guard.level() instanceof ServerLevel level)
                || !(level.getEntity(call.threat()) instanceof LivingEntity threat)) {
            dropHelpTrip();
            return false;
        }
        if (call != helpSeen) {
            helpSeen = call;
            backoffUntil = 0;
        }
        BlockPos threatPos = threat.blockPosition();
        // Some slack, or a helper called from the edge of the range would give up as soon as the threat steps back.
        if (DutyZone.horizontal(state.helpStart(), threatPos)
                > call.reach() + GarrisonConfig.HELP_ARRIVE_DISTANCE.get()) {
            state.endHelp();
            dropHelpTrip();
            return false;
        }
        if (trip != null && trip.kind() != Kind.HELP) {
            guard.getNavigation().stop();
            trip = null;
            detour = false;
            failures = 0;
        }
        if (DutyZone.horizontal(here, threatPos) <= GarrisonConfig.HELP_ARRIVE_DISTANCE.get()) {
            // Arrived: the base mod's goals fight from here; the call stays until the threat dies or it expires.
            guard.getNavigation().stop();
            trip = null;
            if (state.mayTarget(guard, zone, threat)) guard.setTarget(threat);
            return true;
        }
        if (trip == null) {
            if (now < backoffUntil) return true;
            trip = new Trip(Kind.HELP, threatPos, null);
            aimHelp(now);
        } else if (now - helpAimedAt >= HELP_REAIM_TICKS) {
            if (DutyZone.horizontal(trip.goal(), threatPos) > 2) {
                trip = new Trip(Kind.HELP, threatPos, null);
                aimHelp(now);
            } else {
                helpAimedAt = now;
            }
        }
        travel(trip, zone, here, now);
        return true;
    }

    private void aimHelp(long now) {
        legStart = -1;
        bestLeft = Double.MAX_VALUE;
        bestAt = now;
        helpAimedAt = now;
    }

    private void dropHelpTrip() {
        if (trip != null && trip.kind() == Kind.HELP) {
            guard.getNavigation().stop();
            trip = null;
            detour = false;
            failures = 0;
        }
    }

    private void startPlan(DutyZone zone, BlockPos here) {
        guard.getNavigation().stop();
        plan = zone;
        trip = null;
        detour = false;
        failures = 0;
        pauseUntil = 0;
        backoffUntil = 0;
        turn.reset();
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
            case HOME -> zone.contains(here) ? homeTrip(zone, now) : new Trip(Kind.RETURN, returnTarget(zone, here), null);
            case AREA -> areaTrip(zone, here, now);
            case PATROL -> new Trip(Kind.PATROL, patrolPoint(zone), null);
            default -> atSpot(here, zone, zone.anchor()) ? null : new Trip(Kind.SPOT, zone.anchor(), null);
        };
    }

    /** A stroll, or with a claim now and then a long trip to a random loaded claimed chunk. No random call without a claim. */
    private @Nullable Trip homeTrip(DutyZone zone, long now) {
        if (zone.claim() != null) {
            List<BlockPos> others = otherGuards();
            int chance = Spread.tripChance(GarrisonConfig.CLAIM_LONG_TRIP_CHANCE.get(), Spread.crowded(guard.blockPosition(), others));
            if (guard.getRandom().nextInt(chance) == 0) {
                List<BlockPos> candidates = new ArrayList<>();
                for (int attempt = 0; attempt < CLAIM_ATTEMPTS && candidates.size() < Spread.TRIP_CANDIDATES; attempt++) {
                    BlockPos target = zone.randomClaimColumn(guard.getRandom(), this::chunkLoaded).map(this::surface).orElse(null);
                    if (target != null) candidates.add(target);
                }
                BlockPos farthest = Spread.farthest(candidates, others);
                if (farthest != null) return new Trip(Kind.CLAIM, farthest, null);
            }
            return stroll(zone, now, others);
        }
        return stroll(zone, now, List.of());
    }

    /**
     * Where the other guards of this guard's settlement are, or are heading on a long trip; empty without a settlement.
     * Searches the area around the guard, so call it only when a trip is chosen. Guards sharing a mount count once.
     */
    private List<BlockPos> otherGuards() {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<UUID> settlement = duty.membership().settlement();
        if (settlement.isEmpty()) return List.of();
        Map<Object, BlockPos> found = new HashMap<>();
        for (Guard other : guard.level().getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(SPREAD_RANGE, 64, SPREAD_RANGE),
                g -> g != guard && g.isAlive() && g.getTarget() == null
                        && (g.getVehicle() == null || g.getVehicle() != guard.getVehicle())
                        && Memberships.isMemberOf(g.getData(ModAttachments.GUARD_DUTY), settlement.get()))) {
            BlockPos at = claimTarget(other);
            found.put(other.getVehicle() != null ? other.getVehicle() : other, at != null ? at : other.blockPosition());
        }
        return new ArrayList<>(found.values());
    }

    /** The anchor, or with a claim the block of the claim nearest to the guard, at the surface when that chunk is loaded. */
    private BlockPos returnTarget(DutyZone zone, BlockPos here) {
        return zone.nearestClaimColumn(here).map(column -> {
            BlockPos onSurface = surface(column);
            return onSurface != null ? onSurface : column;
        }).orElse(zone.anchor());
    }

    private boolean chunkLoaded(ChunkPos chunk) {
        return guard.level().getChunkSource().hasChunk(chunk.x(), chunk.z());
    }

    /** The column at the walkable surface; null when its chunk is not loaded or nothing stable stands there. Never loads a chunk. */
    private @Nullable BlockPos surface(BlockPos column) {
        LevelChunk chunk = guard.level().getChunkSource()
                .getChunkNow(SectionPos.blockToSectionCoord(column.getX()), SectionPos.blockToSectionCoord(column.getZ()));
        if (chunk == null) return null;
        // A chunk's height is its top block; the guard stands above it.
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ()) + 1;
        BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
        return guard.getNavigation().isStableDestination(pos) ? pos : null;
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
        return stroll(zone, now, List.of());
    }

    /** A stroll; with {@code others} (guards of the settlement) spots away from them are preferred. */
    private @Nullable Trip stroll(DutyZone zone, long now, List<BlockPos> others) {
        RandomSource random = guard.getRandom();
        // Positions weighted negative infinity are never picked.
        if (Mounts.ridesOwnMount(guard)) {
            // On a horse only cells it can stand on are targets; no candidate means staying put this round.
            List<BlockPos> candidates = new ArrayList<>();
            for (int i = 0; i < MountedStroll.CANDIDATES; i++) {
                Vec3 candidate = LandRandomPos.getPos(guard, STROLL_RANGE, VERTICAL_RANGE,
                        p -> zone.contains(p) ? Spread.strollWeight(random.nextDouble(), p, others) : Double.NEGATIVE_INFINITY);
                if (candidate != null) candidates.add(BlockPos.containing(candidate));
            }
            BlockPos picked = MountedStroll.pick(guard.level(), candidates,
                    MountKind.of(guard.getVehicle().getType()).map(MountKind::headroom).orElse(Rideable.HEADROOM));
            if (picked != null) return new Trip(Kind.STROLL, picked, null);
            pauseUntil = now + pauseAfter(Kind.STROLL);
            return null;
        }
        Vec3 pos = LandRandomPos.getPos(guard, STROLL_RANGE, VERTICAL_RANGE,
                p -> zone.contains(p) ? Spread.strollWeight(random.nextDouble(), p, others) : Double.NEGATIVE_INFINITY);
        if (pos != null) return new Trip(Kind.STROLL, BlockPos.containing(pos), null);
        pauseUntil = now + pauseAfter(Kind.STROLL);
        return null;
    }

    private void travel(Trip current, DutyZone zone, BlockPos here, long now) {
        if (arrived(current, zone, here)) {
            guard.getNavigation().stop();
            if (current.kind() != Kind.STROLL && current.kind() != Kind.HELP && current.kind() != Kind.CLAIM) {
                DutyState.of(guard).targetReached();
                Spot spot = spot(current, zone);
                if (spot != null) GarrisonData.get(guard.level().getServer()).clearBlocked(zone.territory().id(), spot.shape(), spot.point());
            }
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
        if (!guard.getNavigation().isDone() || !canPath || !searchDue(now)) return;
        double left = Math.sqrt(current.goal().distSqr(here));
        boolean noProgress = legStart >= 0 && left > legStart - 1;
        if (noProgress) {
            fail(current, zone, here, now);
        } else if (!startLeg(current, here, left)) {
            if (tooWet) {
                // A roaming trip that needs a swim is dropped; the next one picks another spot after a short pause.
                tooWet = false;
                guard.getNavigation().stop();
                trip = null;
                detour = false;
                pauseUntil = now + WET_PAUSE;
            } else {
                fail(current, zone, here, now);
            }
        }
    }

    /**
     * Why: a path search is the costly part of duty movement. Spread over the interval by entity id and capped per
     * tick, a crowd that sets out together does not plan all its paths in the same tick.
     */
    private boolean searchDue(long now) {
        return turn.take(now, guard.getId(), budget(guard.level().dimension()), GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.get());
    }

    static PathSchedule.Budget budget(ResourceKey<Level> dimension) {
        return BUDGETS.computeIfAbsent(dimension, d -> new PathSchedule.Budget());
    }

    /** Most duty path searches seen in one tick in this level since the last reset; read by tests. */
    public static int peakSearchesPerTick(ResourceKey<Level> dimension) {
        return budget(dimension).peak();
    }

    public static void resetPeakSearches(ResourceKey<Level> dimension) {
        budget(dimension).resetPeak();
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
        if (step == null) {
            step = left > DIRECT_DISTANCE ? towards(here, goal, LEG_LENGTH / left) : goal;
            if (left > DIRECT_DISTANCE && current.kind() != Kind.HELP) step = dryNear(step, goal);
        }
        PathNavigation navigation = guard.getNavigation();
        searches++;
        // A horse stops up to a block before the end of its path, so its path must lead to the patrol point itself.
        boolean exact = current.kind() == Kind.SPOT || current.kind() == Kind.PATROL && Mounts.ridesOwnMount(guard);
        // Duty trips walk around water; a help call crosses it.
        boolean avoid = current.kind() != Kind.HELP;
        Path path;
        if (avoid) WaterAvoid.begin(guard);
        try {
            path = navigation.createPath(step, exact ? 0 : 1);
        } finally {
            if (avoid) WaterAvoid.end();
        }
        tooWet = false;
        if (path != null && (current.kind() == Kind.STROLL || current.kind() == Kind.CLAIM)) {
            Path checked = path;
            tooWet = WaterRoute.tooWet(checked.getNodeCount(), i -> {
                BlockPos at = checked.getNodePos(i);
                return guard.level().getFluidState(at).is(FluidTags.WATER);
            }, WaterRoute.MAX_WET_NODES);
            if (tooWet) return false;
        }
        boolean slow = current.kind() == Kind.STROLL || current.kind() == Kind.CLAIM || current.kind() == Kind.PATROL;
        return path != null && navigation.moveTo(path, Camels.dutyModifier(guard, slow, slow ? STROLL_SPEED : TRAVEL_SPEED));
    }

    private boolean isWater(BlockPos at) {
        return guard.level().getFluidState(at).is(FluidTags.WATER) || guard.level().getFluidState(at.below()).is(FluidTags.WATER);
    }

    /** Why: a leg target in a lake forces a swim. Moves it to the dry standing cell nearby that is closest to the goal. */
    private BlockPos dryNear(BlockPos target, BlockPos goal) {
        if (!isWater(target)) return target;
        Level level = guard.level();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    BlockPos c = target.offset(dx, dy, dz);
                    if (isWater(c) || !level.getBlockState(c).getCollisionShape(level, c).isEmpty()
                            || !level.getBlockState(c.above()).getCollisionShape(level, c.above()).isEmpty()
                            || level.getBlockState(c.below()).getCollisionShape(level, c.below()).isEmpty()) continue;
                    double d = c.distSqr(goal);
                    if (d < bestDist) {
                        bestDist = d;
                        best = c;
                    }
                }
            }
        }
        return best != null ? best : target;
    }

    private static BlockPos towards(BlockPos from, BlockPos to, double part) {
        return BlockPos.containing(Mth.lerp(part, from.getX(), to.getX()) + 0.5,
                Mth.lerp(part, from.getY(), to.getY()), Mth.lerp(part, from.getZ(), to.getZ()) + 0.5);
    }

    private void fail(Trip failed, DutyZone zone, BlockPos here, long now) {
        fails++;
        reportFailure(failed, zone);
        guard.getNavigation().stop();
        trip = null;
        backoffUntil = now + BACKOFF;
        failures++;
        // Next to the goal the direct search already covered the surroundings; a detour would only lead the guard away.
        detour = !zone.contains(here) && Math.sqrt(failed.goal().distSqr(here)) > DETOUR_DISTANCE;
        if (failed.kind() == Kind.HELP) {
            if (failures >= HELP_ATTEMPTS) {
                DutyState.of(guard).endHelp();
                failures = 0;
                detour = false;
            }
            return;
        }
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
     * Posts and homes have only one destination, so those guards wait and try again, until they count as stuck
     * (DutyState: after {@code stuckAfterFailures} failed attempts they hold where they are and retry rarely).
     */
    private void giveUp(Trip stuck, DutyZone zone, long now) {
        giveUps++;
        reportFailure(stuck, zone);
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
            case STROLL, CLAIM -> {
                // The next trip picks another spot.
            }
            case RETURN, SPOT -> backoffUntil = now + BACKOFF;
            case HELP -> DutyState.of(guard).endHelp();
        }
    }

    /** A post or one point of a route; see {@link BlockedSpot}. */
    private record Spot(UUID shape, int point) {}

    /**
     * Counts a failed attempt towards stuck (strolls inside the zone do not count) and re-checks the floor of a post or
     * patrol point the guard could not reach (Phase 1.3). Must run before the patrol step moves on.
     */
    private void reportFailure(Trip failed, DutyZone zone) {
        if (failed.kind() == Kind.STROLL || failed.kind() == Kind.CLAIM || failed.kind() == Kind.HELP) return;
        DutyState.of(guard).tripFailed(guard, target(failed, zone));
        Spot spot = spot(failed, zone);
        if (spot == null || !(guard.level() instanceof ServerLevel level) || !level.isLoaded(failed.goal())) return;
        GarrisonData data = GarrisonData.get(level.getServer());
        UUID territory = zone.territory().id();
        Optional<String> refusal = Footing.check(level, failed.goal());
        if (refusal.isPresent()) data.markBlocked(territory, new BlockedSpot(spot.shape(), spot.point(), failed.goal(), refusal.get()));
        else data.clearBlocked(territory, spot.shape(), spot.point());
    }

    /** The post or patrol point a trip leads to; null for every other trip. */
    private @Nullable Spot spot(Trip trip, DutyZone zone) {
        if (zone.territory() == null) return null;
        if (trip.kind() == Kind.PATROL && zone.route() != null) {
            int[] cycle = zone.route().cycle();
            int index = cycle[Math.min(patrolStep, cycle.length - 1)];
            return new Spot(zone.route().id(), index);
        }
        if (trip.kind() == Kind.SPOT && zone.role() == GuardRole.POST) {
            return zone.territory().posts().stream().filter(p -> p.pos().equals(trip.goal())).findFirst()
                    .map(p -> new Spot(p.id(), BlockedSpot.POST)).orElse(null);
        }
        return null;
    }

    /** What a stuck guard is shown at on the map: its post, route or the area it tried to reach. */
    private @Nullable UUID target(Trip trip, DutyZone zone) {
        if (zone.territory() == null) return null;
        return switch (zone.role()) {
            case POST -> zone.territory().posts().stream().filter(p -> p.pos().equals(zone.anchor())).findFirst().map(Post::id).orElse(null);
            case PATROL -> zone.route() == null ? null : zone.route().id();
            case AREA -> trip.area() != null ? trip.area().id()
                    : zone.territory().areas().isEmpty() ? null : zone.territory().areas().getFirst().id();
            default -> null;
        };
    }

    /** Duty path searches the guard ran so far; read by tests. */
    public static int searches(Guard guard) {
        DutyGoal goal = of(guard);
        return goal == null ? 0 : goal.searches;
    }

    /** Failed paths (no progress or no path) so far; read by tests. */
    public static int fails(Guard guard) {
        DutyGoal goal = of(guard);
        return goal == null ? 0 : goal.fails;
    }

    /** The target of the guard's current long claim trip, or null; read by tests. */
    public static @Nullable BlockPos claimTarget(Guard guard) {
        DutyGoal goal = of(guard);
        return goal == null || goal.trip == null || goal.trip.kind() != Kind.CLAIM ? null : goal.trip.goal();
    }

    /** Trips given up for lack of progress so far; read by tests. */
    public static int giveUps(Guard guard) {
        DutyGoal goal = of(guard);
        return goal == null ? 0 : goal.giveUps;
    }

    private static @Nullable DutyGoal of(Guard guard) {
        for (var wrapped : guard.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof DutyGoal goal) return goal;
        }
        return null;
    }

    private BlockPos patrolPoint(DutyZone zone) {
        int[] cycle = zone.route().cycle();
        return zone.route().points().get(cycle[Math.min(patrolStep, cycle.length - 1)]);
    }

    private void nextPatrolPoint(DutyZone zone) {
        patrolStep = (patrolStep + 1) % zone.route().cycle().length;
    }

    private boolean arrived(Trip trip, DutyZone zone, BlockPos here) {
        return switch (trip.kind()) {
            case STROLL -> DutyZone.horizontal(here, trip.goal()) <= pointReach();
            case CLAIM -> DutyZone.horizontal(here, trip.goal()) <= Math.max(pointReach(), CLAIM_REACH);
            case RETURN -> zone.contains(here);
            case SPOT -> atSpot(here, zone, trip.goal());
            case AREA -> DutyZone.distance(trip.area(), here) <= 0;
            case PATROL -> DutyZone.horizontal(here, trip.goal()) <= pointReach()
                    && Math.abs(here.getY() - trip.goal().getY()) <= DutyZone.HEIGHT_TOLERANCE;
            case HELP -> DutyZone.horizontal(here, trip.goal()) <= GarrisonConfig.HELP_ARRIVE_DISTANCE.get();
        };
    }

    private double pointReach() {
        return Mounts.ridesOwnMount(guard) ? MOUNTED_POINT_REACH : POINT_REACH;
    }

    /** A guard on its own mount aims at the corner of a two-wide path node, so it has arrived anywhere inside the zone. */
    private boolean atSpot(BlockPos here, DutyZone zone, BlockPos spot) {
        if (Mounts.ridesOwnMount(guard)) return zone.contains(here);
        return here.getX() == spot.getX() && here.getZ() == spot.getZ()
                && Math.abs(here.getY() - spot.getY()) <= DutyZone.HEIGHT_TOLERANCE;
    }

    private int pauseAfter(Kind kind) {
        return switch (kind) {
            case STROLL, CLAIM, AREA -> 60 + guard.getRandom().nextInt(160);
            case PATROL -> 40 + guard.getRandom().nextInt(40);
            case RETURN, SPOT -> 20;
            case HELP -> 0;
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
