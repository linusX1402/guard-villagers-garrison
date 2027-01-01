package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.RetreatRules;
import io.github.linusx1402.garrison.rules.RetreatRules.Candidate;
import io.github.linusx1402.garrison.rules.RetreatRules.Phase;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.Zone;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * One guard's retreat: below the health limit in a fight it drops its target and runs (FLEE) to a cleric, the bell or a
 * healthy guard, rests there while it is safe (REST), or fights back when nothing lets it get away (CORNERED). Transient:
 * never saved, after a reload the start rule decides again. The rules are in {@link RetreatRules}; the goal that moves
 * the guard is {@link RetreatGoal}. Reached through {@link DutyState#retreat()}.
 */
public final class RetreatState {
    private static final int SCAN_INTERVAL = 4;
    private static final int REFUGE_SCAN_INTERVAL = 40;
    private static final int REFUGE_UPDATE_INTERVAL = 20;

    private boolean active;
    /** A guard on the back seat that is badly hurt: it stays where it sits, takes no target and heals (see {@link #tickSeated}). */
    private boolean seated;
    private Phase phase = Phase.FLEE;
    private int starts;
    private long unsafeSince = -1;
    private long safeSince = -1;
    private long lastRise;
    private float lastHealth;
    private long noStartUntil;
    private long lastScan = -1000;
    private long lastRefugeScan = -1000;
    private long lastRefugeUpdate;
    private @Nullable UUID threatId;
    private double threatDistance = -1;
    /** Distance of the nearest enemy that targets the guard (-1: none), and until when the guard counts as hunted by it. */
    private double hunterDistance = -1;
    private long huntedUntil;
    private long huntedCloseUntil;
    private boolean hurtRecently;
    private int failures;
    private @Nullable UUID corneredTarget;
    private long farSince = -1;
    private final PathSchedule.Turn turn = new PathSchedule.Turn();

    private @Nullable Refuge refuge;
    private boolean arrived;
    private boolean wantsPath;
    private List<Refuge> known = List.of();
    private boolean wasMounted;
    /** Where the current retreat began: the leash of a guard without a usable duty zone. */
    private @Nullable BlockPos origin;
    /** A posted or holding guard that began this retreat away from its post on a horn call: it may retreat, and its leash starts where it began. */
    private boolean fromCall;
    /** Until when a walk back that found no way waits before it searches again. */
    private long walkBackWait;
    private @Nullable BlockPos escortSpot;
    private @Nullable BlockPos escortAnchor;
    private long lastEscortPlan = -1000;
    private static final int PATH_CHECK_INTERVAL = 10;
    /** A walk back is over this close to its goal. */
    private static final int WALK_BACK_ARRIVED = 2;
    private static final int WALK_BACK_WAIT_TICKS = 60;
    private long lastPathCheck;
    private long lastHelperPlan = -1000;
    /** The next plan does not wait for the guard's turn (it still needs the budget): a guard must not stand still at the start. */
    private boolean urgent;
    /** A safe follower that catches up with its leader through the normal follow goals. */
    private boolean catchingUp;
    /** Refuges (entity id or position) without a way to them, and until when they are left out. */
    private final Map<Object, Long> unreachable = new HashMap<>();

    /** {@code anchor}: where the refuge entity stood when planned; {@code score}: a helper's rank value (distance less company). */
    private record Refuge(int group, @Nullable UUID entity, BlockPos pos, BlockPos pathedTo, BlockPos anchor, double score) {
        Refuge at(BlockPos now) {
            return new Refuge(group, entity, now, pathedTo, anchor, score);
        }

        Object key() {
            return entity != null ? entity : pos;
        }

        Refuge pathed() {
            return new Refuge(group, entity, pos, pos, anchor, score);
        }
    }

    public static RetreatState of(Guard guard) {
        return DutyState.of(guard).retreat();
    }

    /** True from the start of a retreat to its end, cornered or not; false for every guard that never retreated. */
    public static boolean isRetreating(Guard guard) {
        return DutyState.of(guard).retreat().active;
    }

    /** The phase of a retreating guard, or null when it does not retreat. */
    public static @Nullable Phase phase(Guard guard) {
        RetreatState s = DutyState.of(guard).retreat();
        return s.active ? s.phase : null;
    }

    /** True while a guard on the back seat sits out its wounds; it never moves, so this is no retreat for the movement goals. */
    public static boolean isSeatedHealing(Guard guard) {
        return DutyState.of(guard).retreat().seated;
    }

    public boolean active() {
        return active;
    }

    public Phase phase() {
        return phase;
    }

    /** The group of the refuge the guard runs to or rests at (see RetreatRules.CLERIC, BELL, GUARD), or -1 for none; read by tests. */
    public int refugeGroup() {
        return refuge == null ? -1 : refuge.group();
    }

    /** How many retreats this guard started since it was loaded; read by tests (no flicker). */
    public int starts() {
        return starts;
    }

    /**
     * The goal's condition: true for FLEE and REST. Cornered the guard fights instead, and a safe follower whose leader walked
     * on follows as usual (and teleports) while it goes on healing.
     */
    boolean moves(Guard guard) {
        if (!active || phase == Phase.CORNERED) return false;
        LivingEntity leader = guard.isFollowing() ? guard.getOwner() : null;
        catchingUp = leader != null && leader.isAlive() && leader.level() == guard.level()
                && RetreatRules.followsLeader(phase == Phase.REST, guard.distanceTo(leader), catchingUp);
        return !catchingUp;
    }

    /** The enemy that corners the guard: the one target it may have, also beyond its duty's chase limit. */
    boolean cornersMe(LivingEntity target) {
        return active && phase == Phase.CORNERED && target.getUUID().equals(corneredTarget);
    }

    /** The guard cannot go on as it did: plan at once instead of at its next turn. */
    void hurry() {
        wantsPath = true;
        urgent = true;
    }

    @Nullable LivingEntity threat(ServerLevel level) {
        return threatId != null && level.getEntity(threatId) instanceof LivingEntity e && e.isAlive() ? e : null;
    }

    /** True if a new target must be refused: always while retreating, except the enemy that corners the guard. */
    public static boolean vetoes(Guard guard, LivingEntity target) {
        RetreatState s = DutyState.of(guard).retreat();
        return s.seated || s.active && !s.cornersMe(target);
    }

    /** True for a guard hurt badly enough to retreat as soon as it is in a fight: it must not start a combat drink before. */
    static boolean wouldRetreat(Guard guard) {
        return RetreatRules.shouldStart(GarrisonConfig.RETREAT_ENABLED.get(), guard.getHealth(), guard.getMaxHealth(),
                GarrisonConfig.RETREAT_BELOW_PERCENT.get(), true, false, guard.level().getGameTime(), DutyState.of(guard).retreat().noStartUntil)
                && !excluded(guard);
    }

    /** What keeps a guard off the retreat: a vehicle that is not its own mount, a fixed post. Followers and riders retreat. */
    private static boolean excluded(Guard guard) {
        return guard.isPassenger() && !Mounts.ridesOwnMount(guard) || onPost(guard);
    }

    /** A guard at its fixed post: it fights on. Away from it on a call it may retreat like a home guard. */
    private static boolean onPost(Guard guard) {
        return postRole(guard) && !awayOnCall(guard);
    }

    private static boolean postRole(Guard guard) {
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        return zone != null && (zone.role() == GuardRole.POST || zone.role() == GuardRole.CAMP_POST);
    }

    private static boolean awayOnCall(Guard guard) {
        DutyState state = DutyState.of(guard);
        DutyZone zone = state.activeZone(guard);
        return zone != null && state.help(guard) != null && zone.distance(guard.blockPosition()) > 0;
    }

    /** Called every tick of every guard from {@code DutyEvents.onTick}; healthy guards leave after the health check. */
    void tick(Guard guard, ServerLevel level) {
        if (seated) {
            tickSeated(guard, level);
            return;
        }
        float health = guard.getHealth();
        float max = guard.getMaxHealth();
        if (!active) {
            if (!RetreatRules.below(health, max, GarrisonConfig.RETREAT_BELOW_PERCENT.get())) return;
            long now = level.getGameTime();
            boolean fight = RetreatRules.inFight(guard.getTarget() != null, hurtByLiving(guard));
            if (!fight || !RetreatRules.shouldStart(GarrisonConfig.RETREAT_ENABLED.get(), health, max,
                    GarrisonConfig.RETREAT_BELOW_PERCENT.get(), true, false, now, noStartUntil)) return;
            if (staysSeated(guard) && GarrisonConfig.RETREAT_ENABLED.get()) {
                beginSeated(guard, now);
                return;
            }
            if (excluded(guard)) return;
            begin(guard, level, now);
            return;
        }
        long now = level.getGameTime();
        if (health != lastHealth) {
            if (health > lastHealth) lastRise = now;
            lastHealth = health;
        }
        // A dying horse has lost its link to the guard already; the guard goes on on foot.
        boolean carried = guard.isPassenger() && !Mounts.ridesOwnMount(guard)
                && !(guard.getVehicle() instanceof AbstractHorse h && h.isDeadOrDying());
        if (!guard.isAlive() || carried || !GarrisonConfig.RETREAT_ENABLED.get()) {
            finish(guard, 0);
            return;
        }
        if (now - lastScan < SCAN_INTERVAL) return;
        lastScan = now;
        scan(guard, level, now);
    }

    /**
     * The back seat never flees and never steers: it drops its target, refuses new ones and heals on the seat. If it does
     * not get to safety in time it gives up and fights again, like a guard that runs.
     */
    private void beginSeated(Guard guard, long now) {
        seated = true;
        unsafeSince = now;
        lastScan = now;
        starts++;
        DutyState.of(guard).endHelp();
        dropTarget(guard);
    }

    /** Behind the driver, or in front only as its stand-in during the remount window: both heal on the seat (GunnerGate holds them). */
    private static boolean staysSeated(Guard guard) {
        return Seats.isGunner(guard) || Seats.steersForDriver(guard);
    }

    private void tickSeated(Guard guard, ServerLevel level) {
        int back = RetreatRules.effectiveReturn(GarrisonConfig.RETREAT_BELOW_PERCENT.get(), GarrisonConfig.RETREAT_RETURN_PERCENT.get());
        if (!guard.isAlive() || !staysSeated(guard) || !GarrisonConfig.RETREAT_ENABLED.get()
                || RetreatRules.percent(guard.getHealth(), guard.getMaxHealth()) >= back) {
            seated = false;
            RetreatGuarding.end(guard);
            return;
        }
        if (guard.getTarget() != null) dropTarget(guard);
        long now = level.getGameTime();
        if (now - lastScan >= SCAN_INTERVAL) {
            lastScan = now;
            if (seatedGivesUp(guard, level, now)) return;
        }
        RetreatGuarding.rest(guard, null);
    }

    /** Ends the healing on the seat after {@code giveUpSeconds} without safety, and names the enemy (as {@link #scan} does). */
    private boolean seatedGivesUp(Guard guard, ServerLevel level, long now) {
        findThreat(guard, level);
        if (RetreatRules.safe(hurtByLiving(guard), threatDistance)) {
            unsafeSince = -1;
            return false;
        }
        if (unsafeSince < 0) unsafeSince = now;
        int giveUp = GarrisonConfig.RETREAT_GIVE_UP_SECONDS.get();
        if (now - unsafeSince < giveUp * 20L) return false;
        LivingEntity enemy = threat(level);
        seated = false;
        noStartUntil = now + giveUp * 20L;
        RetreatGuarding.end(guard);
        if (enemy != null) guard.setTarget(enemy);
        return true;
    }

    /** A recent hit; from an enemy left far behind it no longer counts, except for a follower: once safe it teleports back to its player. */
    private static boolean hurtByLiving(Guard guard) {
        LivingEntity by = guard.getLastHurtByMob();
        return by != null && by.isAlive() && (guard.isFollowing() || guard.distanceTo(by) <= RetreatRules.ENEMY_SCAN_RADIUS) && RetreatRules.hurtRecently(guard.tickCount, guard.getLastHurtByMobTimestamp(), true);
    }

    private void begin(Guard guard, ServerLevel level, long now) {
        active = true;
        phase = Phase.FLEE;
        origin = guard.blockPosition();
        fromCall = postRole(guard); // only reached for a post role when away on a call (else excluded)
        walkBackWait = 0;
        starts++;
        unsafeSince = now;
        safeSince = -1;
        lastRise = now;
        lastHealth = guard.getHealth();
        failures = 0;
        refuge = null;
        arrived = false;
        hurry();
        catchingUp = false;
        huntedUntil = 0;
        huntedCloseUntil = 0;
        hunterDistance = -1;
        unreachable.clear();
        escortSpot = null;
        escortAnchor = null;
        wasMounted = Mounts.ridesOwnMount(guard);
        known = List.of();
        lastRefugeScan = -1000;
        lastScan = -1000;
        corneredTarget = null;
        farSince = -1;
        turn.reset();
        DutyState.of(guard).endHelp();
        dropTarget(guard);
        // The base mod's run-to-eat is a priority 1 move goal too and would not give way to ours.
        List.copyOf(guard.goalSelector.getAvailableGoals()).stream().filter(g -> g.getGoal() instanceof Guard.GuardRunToEatGoal).forEach(WrappedGoal::stop);
        scan(guard, level, now);
    }

    /** Every target goal left running would remember the dropped enemy and block new targets (as {@link LeashGoal} does). */
    private static void dropTarget(Guard guard) {
        List.copyOf(guard.targetSelector.getAvailableGoals()).forEach(WrappedGoal::stop);
        TargetingGoals.forget(guard);
        guard.setTarget(null);
        guard.getNavigation().stop();
    }

    private void finish(Guard guard, int giveUpTicks) {
        boolean wasCornered = phase == Phase.CORNERED;
        escortSpot = null;
        escortAnchor = null;
        active = false;
        phase = Phase.FLEE;
        refuge = null;
        arrived = false;
        known = List.of();
        corneredTarget = null;
        failures = 0;
        farSince = -1;
        threatId = null;
        threatDistance = -1;
        turn.reset();
        if (giveUpTicks > 0) noStartUntil = guard.level().getGameTime() + giveUpTicks;
        if (!wasCornered) guard.getNavigation().stop();
        RetreatGuarding.end(guard);
    }

    /** Looks around (every 4 ticks): threat, safety, phase changes, end conditions. */
    private void scan(Guard guard, ServerLevel level, long now) {
        findThreat(guard, level);
        boolean safe = RetreatRules.safe(hurtByLiving(guard), threatDistance) && !RetreatRules.stillHunted(now, huntedUntil);
        if (safe) {
            if (safeSince < 0) safeSince = now;
            unsafeSince = -1;
        } else {
            if (unsafeSince < 0) unsafeSince = now;
            if (RetreatRules.holdsGiveUp(RetreatRules.stillHunted(now, huntedUntil), phase)) unsafeSince = now;
            safeSince = -1;
        }
        int below = GarrisonConfig.RETREAT_BELOW_PERCENT.get();
        int giveUp = GarrisonConfig.RETREAT_GIVE_UP_SECONDS.get();
        RetreatRules.End end = RetreatRules.end(guard.getHealth(), guard.getMaxHealth(), below, GarrisonConfig.RETREAT_RETURN_PERCENT.get(),
                now, unsafeSince, safeSince, lastRise, giveUp);
        if (end != RetreatRules.End.NONE || postRole(guard) && !fromCall) {
            boolean gaveUp = end == RetreatRules.End.GAVE_UP;
            LivingEntity enemy = threat(level);
            finish(guard, gaveUp ? giveUp * 20 : 0);
            // The hurt-by goal used up the last hit while targets were refused: name the enemy, or it waits for the next one.
            if (gaveUp && enemy != null && guard.getTarget() == null) guard.setTarget(enemy);
            return;
        }
        if (phase == Phase.CORNERED) {
            LivingEntity enemy = corneredTarget == null ? null : level.getEntity(corneredTarget) instanceof LivingEntity e ? e : null;
            boolean alive = enemy != null && enemy.isAlive();
            if (alive && guard.distanceTo(enemy) > RetreatRules.CORNER_FREE_DISTANCE) {
                if (farSince < 0) farSince = now;
            } else {
                farSince = -1;
            }
            boolean over = RetreatRules.corneredOver(alive, farSince, now);
            if (!over && guard.getTarget() != enemy) {
                guard.setTarget(enemy);
                over = guard.getTarget() != enemy; // a mob guards never attack (a creeper): run on rather than stand there
            }
            if (over) {
                phase = Phase.FLEE;
                failures = 0;
                corneredTarget = null;
                farSince = -1;
                hurry();
                dropTarget(guard);
            }
            return;
        }
        if (RetreatRules.cornered(threatDistance, failures)) {
            LivingEntity enemy = threat(level);
            if (enemy != null) {
                phase = Phase.CORNERED;
                corneredTarget = enemy.getUUID();
                farSince = -1;
                guard.getNavigation().stop();
                RetreatGuarding.end(guard);
                guard.setTarget(enemy);
                return;
            }
        }
        Phase wanted = safe ? Phase.REST : Phase.FLEE;
        if (wanted != phase) {
            phase = wanted;
            if (wanted == Phase.FLEE) wantsPath = true;
        }
        if (arrived && (refuge == null || refuge.group() != RetreatRules.GUARD) && RetreatRules.threatBreaksRest(true, threatDistance)) {
            refuge = null;
            arrived = false;
            hurry();
        }
        LivingEntity threat = threat(level);
        if (refuge != null && !arrived && threat != null && RetreatRules.cutOff(candidate(guard, threat, refuge, null))) {
            refuge = null;
            hurry();
        }
    }

    /** Nearest of: the guard's target, its last attacker (recent), mobs within 16 blocks that target it. */
    private void findThreat(Guard guard, ServerLevel level) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        List<LivingEntity> candidates = new ArrayList<>();
        if (guard.getTarget() != null) candidates.add(guard.getTarget());
        if (hurtByLiving(guard)) candidates.add(guard.getLastHurtByMob());
        List<Mob> found = level.getEntitiesOfClass(Mob.class, guard.getBoundingBox().inflate(RetreatRules.SHOOTER_HUNTER_RADIUS),
                m -> m != guard && m.isAlive() && !m.isNoAi() && isHunter(guard, m)); // a mob without AI cannot chase
        List<Mob> targeting = level.getEntitiesOfClass(Mob.class, guard.getBoundingBox().inflate(RetreatRules.THREAT_RADIUS),
                m -> m != guard && m.isAlive() && m.isNoAi() && m.getTarget() == guard);
        List<Mob> hunters = found;
        candidates.addAll(found);
        candidates.addAll(targeting);
        long tick = level.getGameTime();
        hunterDistance = -1;
        for (Mob m : hunters) {
            double d = guard.distanceTo(m);
            if (hunterDistance < 0 || d < hunterDistance) hunterDistance = d;
        }
        huntedUntil = RetreatRules.huntedUntil(tick, hunterDistance, RetreatRules.SHOOTER_HUNTER_RADIUS, huntedUntil);
        huntedCloseUntil = RetreatRules.huntedUntil(tick, hunterDistance, RetreatRules.HUNTED_FOLLOWER_RADIUS, huntedCloseUntil);
        for (LivingEntity e : candidates) {
            if (!e.isAlive()) continue;
            double d = guard.distanceTo(e);
            if (d < bestDistance) {
                best = e;
                bestDistance = d;
            }
        }
        threatId = best == null ? null : best.getUUID();
        threatDistance = best == null ? -1 : bestDistance;
    }

    /** Whether the mob hunts the guard (see {@link RetreatRules#closeHunter}): it may target anyone, a friend holding it in melee excepted. */
    private static boolean isHunter(Guard guard, Mob m) {
        double d = guard.distanceTo(m);
        if (d > RetreatRules.SHOOTER_HUNTER_RADIUS) return false;
        LivingEntity target = m.getTarget();
        boolean targetsGuard = target == guard;
        boolean shooter = m instanceof net.minecraft.world.entity.monster.RangedAttackMob || m instanceof net.minecraft.world.entity.monster.CrossbowAttackMob;
        boolean held = target != null && !targetsGuard && m.distanceTo(target) <= RetreatRules.HELD_BY_FRIEND
                && d > RetreatRules.HELD_BY_FRIEND && (target instanceof Guard || target instanceof Villager || target instanceof net.minecraft.world.entity.player.Player);
        boolean sight = guard.hasLineOfSight(m);
        // An enderman or zombified piglin that is after nobody is no danger, or the guard would never come to rest near one.
        boolean calm = m instanceof net.minecraft.world.entity.NeutralMob && target == null;
        return RetreatRules.closeHunter(d, sight, targetsGuard, shooter, m instanceof Enemy && !calm, held);
    }

    /** Enemies the guard can attack within {@link RetreatRules#ENEMY_SCAN_RADIUS} blocks, and the threat. */
    private static List<LivingEntity> enemies(Guard guard, ServerLevel level, @Nullable LivingEntity threat) {
        double radius = RetreatRules.ENEMY_SCAN_RADIUS;
        List<LivingEntity> list = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(radius),
                e -> e instanceof Enemy && e != guard && e.isAlive() && guard.distanceTo(e) <= radius && guard.canAttack(e)));
        if (threat != null && threat.isAlive() && !list.contains(threat)) list.add(threat);
        return list;
    }

    /** Every 10 ticks of a walk: an enemy that moved into the rest of the path stops the guard and makes it plan at once. */
    private void recheckPath(Guard guard, ServerLevel level, long now) {
        if (now - lastPathCheck < PATH_CHECK_INTERVAL) return;
        lastPathCheck = now;
        Path path = guard.getNavigation().getPath();
        if (path == null || path.isDone()) return;
        if (RetreatMove.pathBlocked(guard, path, enemies(guard, level, threat(level)))) {
            guard.getNavigation().stop();
            hurry();
        }
    }

    /** Called by the goal every tick: keeps the guard on its way and plans a new one when it needs it. */
    void steer(Guard guard, ServerLevel level) {
        if (!active || phase == Phase.CORNERED) return;
        long now = level.getGameTime();
        boolean mounted = Mounts.ridesOwnMount(guard);
        if (mounted != wasMounted) { // the horse died or the guard was unseated: the old path belongs to the other navigation
            wasMounted = mounted;
            hurry();
        }
        recheckPath(guard, level, now);
        if (guard.isFollowing() || DutyState.isHoldingForLeader(guard)) {
            steerFollower(guard, level, now);
            return;
        }
        steerRefuge(guard, level, now, false);
    }

    /** The walk to a refuge or helper; a follower that cannot reach its player uses it too, with helpers only. */
    private void steerRefuge(Guard guard, ServerLevel level, long now, boolean follower) {
        var nav = guard.getNavigation();
        Refuge r = refuge;
        if (r != null && r.entity() != null && now - lastRefugeUpdate >= REFUGE_UPDATE_INTERVAL) {
            lastRefugeUpdate = now;
            if (level.getEntity(r.entity()) instanceof LivingEntity e && e.isAlive()) {
                if (r.group() == RetreatRules.GUARD) {
                    // The spot stays; the guard plans again when the helper walked off, fled, or an enemy comes close.
                    boolean gone = e instanceof Guard g && (isRetreating(g) || g.isNoAi());
                    double moved = Math.sqrt(e.blockPosition().distSqr(r.anchor()));
                    if (RetreatRules.helperReplan(gone, moved, arrived ? threatDistance : -1, now - lastHelperPlan, gone)) {
                        refuge = null;
                        r = null;
                        arrived = false;
                        hurry();
                    }
                } else {
                    r = r.at(e.blockPosition());
                    refuge = r;
                    if (RetreatRules.refugeMoved(Math.sqrt(r.pos().distSqr(r.pathedTo())))) wantsPath = true;
                }
            } else {
                refuge = null;
                r = null;
                arrived = false;
                hurry();
            }
        }
        if (r != null) {
            boolean near = RetreatRules.arrived(Math.sqrt(guard.blockPosition().distSqr(r.pos())));
            if (near && RetreatRules.stillHunted(now, huntedUntil)) {
                // Behind friends is not safe while the enemy still hunts the guard: on to another refuge, or away.
                unreachable.put(r.key(), now + RetreatRules.UNREACHABLE_TICKS);
                refuge = null;
                r = null;
                arrived = false;
                wantsPath = true;
                hurry();
            }
        }
        if (r != null) {
            boolean near = RetreatRules.arrived(Math.sqrt(guard.blockPosition().distSqr(r.pos())));
            if (near && !arrived) nav.stop();
            arrived = near;
            // Resting behind a helper: on to a cleric or the bell when there is one (checked with every refuge scan).
            if (arrived && !wantsPath && !follower && phase == Phase.REST && r.group() == RetreatRules.GUARD
                    && now - lastRefugeScan >= REFUGE_SCAN_INTERVAL) wantsPath = true;
            if (arrived && !wantsPath) return;
            if (!arrived && RetreatMove.legEnding(guard, r.pos())) wantsPath = true;
        }
        // Backing away it plans the next stretch in time, so it does not stop with the enemy behind it.
        if (r == null && phase == Phase.FLEE && RetreatMove.pathEnding(guard)) wantsPath = true;
        boolean idle = nav.isDone();
        if (r == null && phase == Phase.REST && !follower && walkBack(guard, level, now)) return;
        if (r == null && phase == Phase.REST && !wantsPath) return; // safe and nowhere to go: stay
        if (!wantsPath && !idle) return;
        if (mayPlan(guard, level, now)) plan(guard, level, now, follower);
    }

    /** The leash of a retreat: blocks past the duty zone (where the retreat began for a guard without one). */
    private RetreatMove.Leash leash(Guard guard) {
        return new RetreatMove.Leash(fromCall ? null : DutyState.of(guard).activeZone(guard), origin != null ? origin : guard.blockPosition(), GarrisonConfig.RETREAT_LEASH.get());
    }

    /** Safe but outside its zone with no refuge: walks back towards the zone. True while that is going on. */
    private boolean walkBack(Guard guard, ServerLevel level, long now) {
        RetreatMove.Leash leash = leash(guard);
        BlockPos here = guard.blockPosition();
        if (leash.excess(here) <= -leash.limit()) return false; // inside the zone: rests
        BlockPos home = leash.home(here);
        if (here.distSqr(home) <= WALK_BACK_ARRIVED * WALK_BACK_ARRIVED) { // as near as the path ends: arrived, rests
            guard.getNavigation().stop();
            return false;
        }
        var nav = guard.getNavigation();
        if (!nav.isDone() && !wantsPath) return true;
        if (now < walkBackWait) return true;
        if (!mayPlan(guard, level, now)) return true;
        RetreatMove.Searches searches = new RetreatMove.Searches(DutyGoal.budget(level.dimension()), now, enemies(guard, level, threat(level)));
        Path path = RetreatMove.towards(guard, home, searches);
        if (path != null && RetreatMove.move(guard, path, RetreatMove.speed(phase))) {
            wantsPath = false;
        } else if (!searches.denied()) {
            walkBackWait = now + WALK_BACK_WAIT_TICKS; // no way, or only through enemies: wait before the next search
        }
        return true;
    }

    /** One plan per turn (20 ticks) within the level's budget; an urgent one skips the turn only. */
    private boolean mayPlan(Guard guard, ServerLevel level, long now) {
        // Ground navigation refuses to plan in mid-air (a knockback); that is no failed path.
        if (!guard.onGround() && !guard.isInLiquid() && !guard.isPassenger()) return false;
        PathSchedule.Budget budget = DutyGoal.budget(level.dimension());
        int cap = GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.get();
        if (!urgent) return turn.take(now, guard.getId(), budget, cap);
        if (!budget.tryAcquire(now, cap)) return false;
        urgent = false;
        return true;
    }

    /** Backs away from the threat; three failures in a row with the enemy in reach mean cornered. */
    private void backAway(Guard guard, LivingEntity threat, RetreatMove.Searches searches, boolean follower) {
        Path away = RetreatMove.pathAway(guard, threat, searches, follower ? null : leash(guard));
        if (away != null && RetreatMove.move(guard, away, RetreatMove.speed(phase))) {
            wantsPath = false;
            failures = 0;
        } else if (searches.denied()) {
            hurry();
        } else {
            failures++;
        }
    }

    /** The spot a follower holds behind its leader (seen from the threat), or null when it backs away instead; read by tests. */
    public @Nullable BlockPos escortSpot() {
        return escortSpot;
    }

    /**
     * A guard that follows a player never runs to a village: it falls back to a spot behind that player, seen from the threat,
     * and keeps it as the player moves. Without a player it can reach (other dimension, dead, offline, farther than maxDistance,
     * or no way to the spot) it runs to healthy guards, or backs away from the threat.
     */
    private void steerFollower(Guard guard, ServerLevel level, long now) {
        var nav = guard.getNavigation();
        LivingEntity threat = threat(level);
        LivingEntity leader = guard.getOwner();
        double max = GarrisonConfig.RETREAT_MAX_DISTANCE.get();
        boolean reachable = leader != null && leader.isAlive() && leader.level() == guard.level() && guard.distanceTo(leader) <= max;
        if (!reachable) {
            if (escortSpot != null) {
                escortSpot = null;
                wantsPath = true;
            }
            steerRefuge(guard, level, now, true);
            return;
        }
        if (refuge != null) { // the player is within reach again: back to it
            refuge = null;
            arrived = false;
            wantsPath = true;
        }
        if (threat != null && RetreatRules.stillHunted(now, huntedCloseUntil)) {
            // Behind the player is not safe while the enemy hunts the guard up close: back away, then return to the player.
            if (escortSpot != null) {
                escortSpot = null;
                wantsPath = true;
            }
            if (!wantsPath && !nav.isDone() && !RetreatMove.pathEnding(guard)) return;
            if (!mayPlan(guard, level, now)) return;
            backAway(guard, threat, new RetreatMove.Searches(DutyGoal.budget(level.dimension()), now, enemies(guard, level, threat)), true);
            return;
        }
        BlockPos spot = escortSpot;
        boolean leaderMoved = spot != null && escortAnchor != null && leader.blockPosition().distSqr(escortAnchor) > 9;
        if (spot != null && !leaderMoved && !wantsPath) {
            if (guard.blockPosition().distSqr(spot) <= 4) nav.stop(); // at the spot (2 blocks)
            else if (nav.isDone() && now - lastEscortPlan >= 20) wantsPath = true; // the path ended short
            if (!wantsPath) return;
        }
        if (!mayPlan(guard, level, now)) return;
        lastEscortPlan = now;
        RetreatMove.Searches searches = new RetreatMove.Searches(DutyGoal.budget(level.dimension()), now, enemies(guard, level, threat));
        BlockPos wanted = RetreatMove.behindSpot(guard, leader, threat);
        Path path = wanted == null ? null : RetreatMove.towards(guard, wanted, searches);
        if (path != null && RetreatMove.move(guard, path, RetreatMove.speed(phase))) {
            escortSpot = wanted;
            escortAnchor = leader.blockPosition();
            wantsPath = false;
            failures = 0;
        } else {
            escortSpot = null; // no way to the leader: helpers, or back away
            planWith(guard, level, now, searches, true);
        }
    }

    private void plan(Guard guard, ServerLevel level, long now, boolean follower) {
        LivingEntity threat = threat(level);
        planWith(guard, level, now, new RetreatMove.Searches(DutyGoal.budget(level.dimension()), now, enemies(guard, level, threat)), follower);
    }

    /** Helpers, cleric, bell in the order of the phase; then backing away. A follower only looks for helpers. */
    private void planWith(Guard guard, ServerLevel level, long now, RetreatMove.Searches searches, boolean follower) {
        double speed = RetreatMove.speed(phase);
        LivingEntity threat = threat(level);
        lastHelperPlan = now;
        Refuge current = refuge;
        RetreatMove.Leash leash = follower ? null : leash(guard);
        int max = GarrisonConfig.RETREAT_MAX_DISTANCE.get();
        if (now - lastRefugeScan >= REFUGE_SCAN_INTERVAL) {
            lastRefugeScan = now;
            known = follower ? List.of() : scanRefuges(guard, level);
        }
        unreachable.values().removeIf(until -> now >= until);
        List<Refuge> open = new ArrayList<>(known.stream().filter(c -> !unreachable.containsKey(c.key())).toList());
        // Resting behind a helper: only a cleric or the bell are worth leaving it for; none, and it stays.
        if (current != null && arrived && current.group() == RetreatRules.GUARD && phase == Phase.REST) {
            for (int i : RetreatRules.rank(open.stream().map(c -> candidate(guard, threat, c, leash)).toList(), max, phase)) {
                if (goTo(guard, open.get(i), speed, searches, now)) return;
                if (searches.denied()) {
                    hurry();
                    return;
                }
            }
            wantsPath = false;
            return;
        }
        // A refuge we already have: only the way to it is new (the next leg, the moving refuge went on, the path ended short).
        if (current != null && !arrived) {
            boolean fit = current.group() == RetreatRules.GUARD
                    ? RetreatRules.helperSpotFree(nearest(searches.enemies(), Vec3.atCenterOf(current.pos())))
                    : !RetreatRules.cutOff(candidate(guard, threat, current, leash));
            if (fit && goTo(guard, current, speed, searches, now)) return;
            refuge = null;
        }
        scanHelpers(guard, level, searches.enemies()).stream().filter(c -> !unreachable.containsKey(c.key())).forEach(open::add);
        for (int i : RetreatRules.rank(open.stream().map(c -> candidate(guard, threat, c, leash)).toList(), max, phase)) {
            if (goTo(guard, open.get(i), speed, searches, now)) return;
            if (searches.denied()) {
                hurry();
                return;
            }
        }
        refuge = null;
        arrived = false;
        if (threat == null) wantsPath = false; // nothing to back away from
        else backAway(guard, threat, searches, follower);
    }

    private boolean goTo(Guard guard, Refuge to, double speed, RetreatMove.Searches searches, long now) {
        boolean helper = to.group() == RetreatRules.GUARD;
        Path path = helper ? RetreatMove.towardsAround(guard, to.pos(), searches) : RetreatMove.towards(guard, to.pos(), searches);
        if (path != null && RetreatMove.move(guard, path, speed)) {
            refuge = to.pathed();
            arrived = false;
            wantsPath = false;
            failures = 0;
            return true;
        }
        if (!helper && !searches.denied()) unreachable.put(to.key(), now + RetreatRules.UNREACHABLE_TICKS);
        return false;
    }

    private static Candidate candidate(Guard guard, @Nullable LivingEntity threat, Refuge r, RetreatMove.@Nullable Leash leash) {
        boolean outside = leash != null && leash.excess(r.pos()) > 0;
        // A helper is not skipped for the enemy near it: the guard stops behind it, and the path rule keeps the way free.
        if (r.group() == RetreatRules.GUARD) return new Candidate(r.group(), r.score(), Double.POSITIVE_INFINITY, outside);
        double toThreat = threat == null ? Double.POSITIVE_INFINITY : Math.sqrt(threat.blockPosition().distSqr(r.pos()));
        return new Candidate(r.group(), Math.sqrt(guard.blockPosition().distSqr(r.pos())), toThreat, outside);
    }

    /** Distance from {@code at} to the nearest of {@code from}, or -1 for none. */
    private static double nearest(List<LivingEntity> from, Vec3 at) {
        double best = -1;
        for (LivingEntity e : from) {
            double d = Math.sqrt(e.distanceToSqr(at));
            if (best < 0 || d < best) best = d;
        }
        return best;
    }

    private static boolean inClaim(GarrisonData data, ServerLevel level, Settlement home, BlockPos pos) {
        return data.zoneAt(level.dimension(), pos, home.id()) == Zone.INSIDE;
    }

    /** Clerics and the bell of the guard's settlement (none outside one). */
    private List<Refuge> scanRefuges(Guard guard, ServerLevel level) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<Settlement> settlement = Memberships.settlementOf(GarrisonData.get(level.getServer()), duty);
        if (settlement.isEmpty()) return List.of();
        Settlement home = settlement.get();
        GarrisonData data = GarrisonData.get(level.getServer());
        int max = GarrisonConfig.RETREAT_MAX_DISTANCE.get();
        List<Refuge> found = new ArrayList<>();
        var box = guard.getBoundingBox().inflate(max);
        for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isBaby() && isCleric(v)
                && inClaim(data, level, home, v.blockPosition()))) {
            found.add(new Refuge(RetreatRules.CLERIC, v.getUUID(), v.blockPosition(), v.blockPosition(), v.blockPosition(), 0));
        }
        level.getPoiManager().findClosest(h -> h.is(PoiTypes.MEETING), guard.blockPosition(), max, PoiManager.Occupancy.ANY)
                .filter(p -> inClaim(data, level, home, p))
                .ifPresent(p -> found.add(new Refuge(RetreatRules.BELL, null, p, p, p, 0)));
        return found;
    }

    /**
     * Healthy guards of the same side (settlement or leader) within the retreat distance, fighting or not, with the spot behind
     * each, seen from the enemy nearest to it. Whoever shares the guard's mount comes along anyway and is no refuge. A spot with an enemy close to it is left out.
     */
    private List<Refuge> scanHelpers(Guard guard, ServerLevel level, List<LivingEntity> enemies) {
        int max = GarrisonConfig.RETREAT_MAX_DISTANCE.get();
        int returnAt = RetreatRules.effectiveReturn(GarrisonConfig.RETREAT_BELOW_PERCENT.get(), GarrisonConfig.RETREAT_RETURN_PERCENT.get());
        List<Guard> helpers = level.getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(max),
                g -> g != guard && g.getRootVehicle() != guard.getRootVehicle() && g.isAlive() && !g.isNoAi() && !isRetreating(g) && g.distanceTo(guard) <= max
                        && RetreatRules.percent(g.getHealth(), g.getMaxHealth()) >= returnAt && CasterFocusGoal.sameSide(guard, g));
        List<Refuge> found = new ArrayList<>();
        for (Guard h : helpers) {
            LivingEntity foe = null;
            for (LivingEntity e : enemies) {
                if (foe == null || e.distanceToSqr(h) < foe.distanceToSqr(h)) foe = e;
            }
            BlockPos spot = RetreatMove.behindSpot(guard, h, foe);
            if (spot == null || !RetreatRules.helperSpotFree(nearest(enemies, Vec3.atCenterOf(spot)))) continue;
            int company = (int) helpers.stream().filter(o -> o != h && o.distanceTo(h) <= RetreatRules.COMPANY_RADIUS).count();
            found.add(new Refuge(RetreatRules.GUARD, h.getUUID(), spot, spot, h.blockPosition(),
                    RetreatRules.helperScore(guard.distanceTo(h), company)));
        }
        return found;
    }

    private static boolean isCleric(Villager v) {
        return v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("").equals("cleric");
    }
}
