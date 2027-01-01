package io.github.linusx1402.garrison.ai;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import io.github.linusx1402.garrison.settlement.Zone;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Strays drift to villages (Phase 3 "Personal guards and strays"). About every {@code strayScanTicks} a stray looks
 * for the nearest village settlement within {@code strayVillageRange} that is below its guard cap, wanders loosely
 * toward it (waypoints from {@link DriftMath}, spread around the bearing) and joins it as an unowned member once it is
 * inside the settlement radius. A stray that already stands inside a village with room joins at its next look.
 *
 * <p>Priority 4 (see {@link DutyEvents#onJoin}): below combat (2 and 3), above the base mod's strolls (5 and 8), so
 * while it has a target the guard drifts instead of strolling; without one the base strolls run as before. It holds
 * MOVE while it runs, also during the short pauses between waypoints.
 *
 * <p>Runtime state only: nothing is saved, an unloaded stray picks its target again after its next look. It never
 * loads a chunk (a waypoint in an unloaded chunk is skipped) and never teleports. Path searches share the duty budget
 * ({@link PathSchedule}, {@code maxPathSearchesPerTick}) with {@link DutyGoal}.
 */
public final class StrayDriftGoal extends Goal {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** A walk, not a run: between the duty stroll (0.5) and duty travel (0.7). */
    static final double SPEED = 0.6;
    /** Blocks up and down from the guard's feet searched for ground under a waypoint. */
    private static final int VERTICAL_RANGE = 6;
    /** Pause after a waypoint is reached or a step could not be planned, in ticks. */
    private static final int PAUSE_MIN = 10;
    private static final int PAUSE_MAX = 40;
    /** Recorded waypoints kept for tests and debugging. */
    private static final int RECORDED = 32;

    private final Guard guard;
    private final PathSchedule.Turn turn = new PathSchedule.Turn();
    private final Deque<BlockPos> recorded = new ArrayDeque<>();
    private @Nullable UUID target;
    private long nextScan = Long.MIN_VALUE;
    private @Nullable BlockPos waypoint;
    private long pauseUntil;

    public StrayDriftGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** The guard's drift goal, if it has one (every guard gets one on joining a level). */
    public static Optional<StrayDriftGoal> of(Guard guard) {
        return guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g instanceof StrayDriftGoal).map(g -> (StrayDriftGoal) g).findFirst();
    }

    /** The village the stray is heading for; runtime only, for tests and debugging. */
    public Optional<UUID> target() {
        return Optional.ofNullable(target);
    }

    /** The last waypoints chosen, oldest first; runtime only, for tests and debugging. */
    public List<BlockPos> waypoints() {
        return List.copyOf(recorded);
    }

    /**
     * A stray that may drift: no owner, a member of no existing settlement, not a pending worldgen guard (it waits for
     * its own village), no duty of its own, and free: not leashed (nor its horse), riding anything but its own mount, following, fighting, patrolling for the base
     * mod or talking to a player.
     */
    static boolean drifts(Guard guard, GarrisonData data) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        return duty.owner().isEmpty() && !duty.membership().pendingVillage() && !Memberships.isMember(data, duty)
                && duty.role() == GuardRole.UNASSIGNED && duty.leader().isEmpty()
                && !guard.isLeashed() && (!guard.isPassenger() || Mounts.ridesOwnMount(guard))
                && !(guard.getVehicle() instanceof Mob horse && horse.isLeashed()) && !guard.isFollowing() && guard.getTarget() == null
                && !guard.isPatrolling() && !guard.interacting;
    }

    @Override
    public boolean canUse() {
        if (RetreatState.isRetreating(guard)) return false;
        if (!(guard.level() instanceof ServerLevel level)) return false;
        GarrisonData data = GarrisonData.get(level.getServer());
        if (!drifts(guard, data)) {
            target = null;
            return false;
        }
        scanIfDue(level, data);
        return heading(data) != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (!(guard.level() instanceof ServerLevel level)) return false;
        GarrisonData data = GarrisonData.get(level.getServer());
        if (!drifts(guard, data) || heading(data) == null) {
            target = null;
            return false;
        }
        return true;
    }

    @Override
    public void start() {
        guard.getNavigation().stop();
        waypoint = null;
        pauseUntil = 0;
        turn.reset();
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        waypoint = null;
        turn.reset();
    }

    @Override
    public void tick() {
        if (!(guard.level() instanceof ServerLevel level)) return;
        GarrisonData data = GarrisonData.get(level.getServer());
        scanIfDue(level, data);
        Settlement village = heading(data);
        if (village == null) return;
        if (data.zoneAt(guard.level().dimension(), guard.blockPosition(), village.id()) == Zone.INSIDE) {
            join(level, data, village);
            return;
        }
        long now = level.getGameTime();
        if (waypoint != null && !guard.getNavigation().isDone()) return;
        if (waypoint != null) {
            // Reached it, or the path ended: a short pause, so the drift looks like wandering.
            waypoint = null;
            pauseUntil = now + PAUSE_MIN + guard.getRandom().nextInt(PAUSE_MAX - PAUSE_MIN + 1);
        }
        if (now < pauseUntil) return;
        // Ground navigation refuses to plan in mid-air.
        if (!guard.onGround() && !guard.isInLiquid() && !guard.isPassenger()) return;
        if (!turn.take(now, guard.getId(), DutyGoal.budget(level.dimension()), GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.get())) return;
        BlockPos here = guard.blockPosition();
        DriftMath.Point next = DriftMath.next(guard.getRandom(), here.getX() + 0.5, here.getZ() + 0.5,
                village.center().getX() + 0.5, village.center().getZ() + 0.5);
        BlockPos spot = ground(level, BlockPos.containing(next.x(), here.getY(), next.z()));
        if (spot == null || !guard.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, SPEED)) {
            pauseUntil = now + PAUSE_MAX;
            return;
        }
        waypoint = spot;
        if (recorded.size() == RECORDED) recorded.removeFirst();
        recorded.addLast(spot);
    }

    /**
     * Looks for a village about every {@code strayScanTicks}, each stray at its own moment (its first look comes within
     * one interval of loading, offset by its entity id). Joins at once when the guard already stands in the village.
     */
    private void scanIfDue(ServerLevel level, GarrisonData data) {
        long now = level.getGameTime();
        int interval = GarrisonConfig.STRAY_SCAN_TICKS.get();
        if (nextScan == Long.MIN_VALUE) nextScan = now + Math.floorMod(guard.getId(), interval);
        // A lowered interval takes effect without waiting out the old one.
        nextScan = Math.min(nextScan, now + interval);
        if (now < nextScan) return;
        nextScan = now + interval;
        scan(level, data);
    }

    private void scan(ServerLevel level, GarrisonData data) {
        target = null;
        int range = GarrisonConfig.STRAY_VILLAGE_RANGE.get();
        if (range <= 0) return;
        BlockPos here = guard.blockPosition();
        Optional<Settlement> standingIn = data.settlementAt(level.dimension(), here);
        if (standingIn.isPresent() && standingIn.get().kind() == SettlementKind.VILLAGE && Caps.settlementRoom(data, standingIn.get())) {
            join(level, data, standingIn.get());
            return;
        }
        for (Settlement s : data.settlementsWithin(level.dimension(), here, range)) {
            if (s.kind() != SettlementKind.VILLAGE || !Caps.settlementRoom(data, s)) continue;
            target = s.id();
            return;
        }
    }

    /** The target village while it still exists, is in this dimension and has room; else none. */
    private @Nullable Settlement heading(GarrisonData data) {
        if (target == null) return null;
        Optional<Settlement> s = data.settlement(target)
                .filter(v -> v.kind() == SettlementKind.VILLAGE && v.dimension().equals(guard.level().dimension()))
                .filter(v -> Caps.settlementRoom(data, v));
        if (s.isEmpty()) target = null;
        return s.orElse(null);
    }

    /** Joins as an unowned member with a home at the centre, in one write; checks everything again first. */
    private void join(ServerLevel level, GarrisonData data, Settlement village) {
        target = null;
        guard.getNavigation().stop();
        waypoint = null;
        if (data.settlement(village.id()).isEmpty() || !Caps.settlementRoom(data, village) || !drifts(guard, data)) return;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        GuardDuty joined = Memberships.joined(duty, village.id(), Rosters.now(level.getServer()))
                .withRole(GuardRole.HOME).withHome(Optional.of(GlobalPos.of(village.dimension(), village.center())));
        GuardDuties.set(guard, joined);
        LOGGER.debug("Stray guard {} drifted into village {} and joined it", guard.getUUID(), village.id());
    }

    /**
     * A standable spot in the waypoint's column near the guard's height, closest height first; none when the chunk is
     * not loaded or no spot is found (the step is skipped).
     */
    private @Nullable BlockPos ground(ServerLevel level, BlockPos column) {
        if (!level.isLoaded(column)) return null;
        for (int i = 0; i <= 2 * VERTICAL_RANGE; i++) {
            int dy = (i + 1) / 2 * (i % 2 == 0 ? -1 : 1);
            BlockPos feet = column.above(dy);
            if (standable(level, feet)) return feet;
        }
        return null;
    }

    private static boolean standable(ServerLevel level, BlockPos feet) {
        BlockState below = level.getBlockState(feet.below());
        BlockState at = level.getBlockState(feet);
        BlockState head = level.getBlockState(feet.above());
        return !below.getCollisionShape(level, feet.below()).isEmpty() && below.getFluidState().isEmpty()
                && at.getCollisionShape(level, feet).isEmpty() && at.getFluidState().isEmpty()
                && head.getCollisionShape(level, feet.above()).isEmpty();
    }
}
