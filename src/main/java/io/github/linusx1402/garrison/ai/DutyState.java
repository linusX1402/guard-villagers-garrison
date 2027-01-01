package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Homes;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.model.DissolveOutcome;
import io.github.linusx1402.garrison.rules.DissolveRule;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.model.Tombstone;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.LeashMath;
import io.github.linusx1402.garrison.rules.ShotAim;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.configuration.GuardConfig;

/**
 * Per-guard working state shared by the goals and events. Server only. Saved are {@link #underway} (without it a guard
 * that was walking back from far away would look stranded after a reload) and the stuck flag with its spot and next
 * retry, so the flag survives a reload and the roster can show it later.
 */
public final class DutyState {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int VALIDATE_INTERVAL = 20;
    /** How often a guard whose saved home chunk is not loaded looks again (a cheap loaded check, never loads). */
    private static final int HOME_REPAIR_INTERVAL = 100;
    private static final int SEARCH_INTERVAL = 600;
    private static final double BOW_REACH = 15;
    private static final double MELEE_REACH = 3;

    private enum Follow { NONE, FOLLOWING, HOLDING }

    private boolean ticked;
    /** The saved home was checked for hanging in the air (once per load). */
    private boolean homeRepaired;
    private @Nullable GuardDuty validated;
    private boolean wasFollowing;
    /** True for the tick after a follow ended: the guard was dismissed, not moved by someone else. */
    private boolean dismissed;
    /** Set when the guard may have been left far from where it belongs. */
    private boolean checkDistance;
    /** A dismissed home guard found no ground to settle on: it looks again later (not saved). */
    private boolean settlePending;
    private @Nullable BlockPos holdSpot;
    private @Nullable BlockPos awaySpot;
    private @Nullable GuardDuty awayDuty;
    private boolean returning;
    /** An assigned guard that is not waiting anywhere: it is in its zone or walks there, however far that is. */
    private boolean underway;
    /** Failed attempts to reach the duty target; stuck after {@code stuckAfterFailures} (Phase 1.2). Saved while stuck. */
    private final StuckTracker stuck = new StuckTracker();
    /** Where a stuck guard holds: where it gave up. */
    private @Nullable BlockPos stuckSpot;
    /** The post, route or area the stuck guard could not reach; null for a home. */
    private @Nullable UUID stuckTarget;
    /** The assignment the guard got stuck on; another one clears the flag. Null until the first tick after a load. */
    private @Nullable GuardDuty stuckDuty;
    /** True when the last {@link #activeZone} was the guard's own duty zone, not a hold, away or stuck spot. */
    private boolean dutyZoneActive;
    /** Last tick's lead and vehicle: losing either may leave the guard far from where it belongs (Phase 1.4). */
    private boolean wasLeashed;
    private boolean wasPassenger;
    /** Entity id of the vehicle that was the guard's own mount; it stays "own" until the guard leaves it, even after the link was cleared (horse death). */
    private int ownMountVehicleId = -1;
    /** Whether the horse the guard rides (its own) was on a lead last tick. */
    private boolean wasHorseLeashed;
    /** Ticks spent holding for a leader who is offline or in another dimension (Phase 1.5). Saved. */
    private int holdTicks;
    /** The duty last written to the roster; another duty is written at once (catches writes that bypass GuardDuties). */
    private @Nullable GuardDuty rosterDuty;
    /** Whether the last written roster entry says the guard rides its own mount. */
    private boolean rosterMounted;
    /** The mount order / mounted flags last pushed to open guard screens; transient. */
    private boolean shownOrdered, shownMounted;
    /** The horse a Mount order sent the guard to; transient, never saved. Set by the order, cleared by {@link MountGoal}. */
    private MountGoal.@Nullable Target mountTarget;
    /** The player in front of this guard's seat the last time PlayerRiderEvents looked (transient). */
    private @Nullable UUID frontPlayer;

    public @Nullable UUID frontPlayer() {
        return frontPlayer;
    }

    public void setFrontPlayer(@Nullable UUID player) {
        this.frontPlayer = player;
    }


    /** The retreat of a badly hurt guard; transient, never saved. */
    private final RetreatState retreat = new RetreatState();

    public RetreatState retreat() {
        return retreat;
    }

    /** The call for help the guard is answering; transient, never saved (a reload ends it). */
    private @Nullable HelpCall help;
    /** Where the guard stood when it answered; the call ends if the threat gets farther than the help range from it. */
    private @Nullable BlockPos helpStart;

    /** The live call for help, or null; an expired call, a dead or gone threat or another dimension clear it. */
    public @Nullable HelpCall help(Guard guard) {
        HelpCall call = help;
        if (call == null) return null;
        if (!(guard.level() instanceof ServerLevel level) || level.getGameTime() >= call.until()) {
            endHelp();
            return null;
        }
        if (!(level.getEntity(call.threat()) instanceof LivingEntity threat) || !threat.isAlive()) {
            // A horn call is for a whole fight: on to the nearest enemy of it. A normal call ends with its threat.
            HelpCall next = call.range() > 0 ? nextOfFight(level, call) : null;
            if (next == null) {
                endHelp();
                return null;
            }
            help = next;
            call = next;
        }
        return call;
    }

    /** The nearest living enemy within {@link HornRules#FIGHT_RADIUS} of where the call's threat was last seen, as a call of the same range and end. */
    private static @Nullable HelpCall nextOfFight(ServerLevel level, HelpCall call) {
        BlockPos last = level.getEntity(call.threat()) instanceof LivingEntity old ? old.blockPosition() : call.pos();
        double radius = HornRules.FIGHT_RADIUS;
        LivingEntity best = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(last).inflate(radius, 64, radius),
                e -> e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive() && !e.getUUID().equals(call.threat())
                        && DutyZone.horizontal(e.blockPosition(), last) <= radius)) {
            if (best == null || DutyZone.horizontal(e.blockPosition(), last) < DutyZone.horizontal(best.blockPosition(), last)) best = e;
        }
        return best == null ? null : new HelpCall(best.getUUID(), best.blockPosition(), call.until(), call.range());
    }

    public void answer(HelpCall call, BlockPos start) {
        this.help = call;
        this.helpStart = start;
    }

    /** Answers a call from where the threat was; for tests. */
    public void answer(HelpCall call) {
        answer(call, call.pos());
    }

    /** Where the guard stood when it answered the live call (the threat's start position if unknown). */
    public BlockPos helpStart() {
        return helpStart != null ? helpStart : help != null ? help.pos() : BlockPos.ZERO;
    }

    public void endHelp() {
        this.help = null;
        this.helpStart = null;
    }

    /** The horn this guard is blowing before a fight: the enemy it will charge and when it began; transient, never saved. */
    private @Nullable UUID hornTarget;
    private long hornStart;
    private boolean hornBlowing;
    private long hornPausedUntil;
    /** The enemy the guard has blown for and charges now, until when; the target change then passes without another horn. */
    private @Nullable UUID hornDoneTarget;
    private long hornDoneUntil;

    public @Nullable UUID hornTarget() {
        return hornTarget;
    }

    public long hornStart() {
        return hornStart;
    }

    public void startHorn(UUID target, long now) {
        this.hornTarget = target;
        this.hornStart = now;
        this.hornBlowing = false;
    }

    /** The guard has fallen back (or had no need to) and blows now: a hit from here on ends the blow. */
    public void beginHornBlow(long now) {
        this.hornStart = now;
        this.hornBlowing = true;
    }

    public boolean hornBlowing() {
        return hornBlowing;
    }

    public void endHorn() {
        this.hornTarget = null;
        this.hornBlowing = false;
    }

    /** The guard gave its horn up: no new try for any target until then, or it would step back again with every new target. */
    public void pauseHorn(long until) {
        this.hornPausedUntil = until;
    }

    public boolean hornPaused(long now) {
        return now < hornPausedUntil;
    }

    public void hornDone(UUID target, long until) {
        this.hornDoneTarget = target;
        this.hornDoneUntil = until;
    }

    public boolean hornDoneFor(UUID target, long now) {
        return target.equals(hornDoneTarget) && now < hornDoneUntil;
    }

    public MountGoal.@Nullable Target mountTarget() {
        return mountTarget;
    }

    public void setMountTarget(MountGoal.@Nullable Target target) {
        this.mountTarget = target;
    }

    public static DutyState of(Guard guard) {
        return guard.getData(ModAttachments.DUTY_STATE);
    }

    /** Called when trust removal ends a follow: a guard left far away counts as away, it is not dismissed. */
    public void followRevoked() {
        wasFollowing = false;
        checkDistance = true;
    }

    /** True for an assigned guard that waits where it was dismissed because its assignment is too far away. */
    public boolean isAway() {
        return awaySpot != null;
    }

    /** True from leaving the chase limit until the guard is back in its zone. */
    public boolean isReturning() {
        return returning;
    }

    /** True for a guard that failed {@code stuckAfterFailures} times to reach its duty and holds where it gave up. */
    public boolean isStuck() {
        return stuck.stuck();
    }

    /** True for a guard whose leader is online in another level (or offline): it holds still for them (Follow.HOLDING). */
    public static boolean isHoldingForLeader(Guard guard) {
        return follow(guard, guard.getData(ModAttachments.GUARD_DUTY)) == Follow.HOLDING;
    }

    /** The post, route or area a stuck guard cannot reach; empty when it is not stuck or its target is a home. */
    public Optional<UUID> stuckTarget() {
        return stuck.stuck() ? Optional.ofNullable(stuckTarget) : Optional.empty();
    }

    /** Called by {@link Rosters#update}: this duty is now on the roster. */
    void rosterWritten(GuardDuty duty, boolean mounted) {
        rosterDuty = duty;
        rosterMounted = mounted;
    }

    /** A new order from a player (assign, home, stay, follow): the guard tries afresh. */
    public void orderGiven() {
        clearStuck();
        endHelp();
    }

    /**
     * One failed attempt to reach the duty target (DutyGoal's fail or give-up). Only counts while the guard works on
     * its own duty, not while it holds for a leader, waits as away or holds as stuck.
     */
    void tripFailed(Guard guard, @Nullable UUID target) {
        if (retreat.active()) return; // running away is not a failure to reach the duty
        if (!dutyZoneActive) return;
        long now = guard.level().getGameTime();
        if (stuck.failed(now, GarrisonConfig.STUCK_AFTER_FAILURES.get(), GarrisonConfig.STUCK_RETRY_TICKS.get())) {
            stuckSpot = guard.blockPosition();
            stuckTarget = target;
            stuckDuty = guard.getData(ModAttachments.GUARD_DUTY);
        }
    }

    /** The guard reached its duty target or stands in its zone: the count starts again and the flag clears. */
    void targetReached() {
        if (dutyZoneActive && (stuck.stuck() || stuck.failures() > 0)) clearStuck();
    }

    private void clearStuck() {
        stuck.clear();
        stuckSpot = null;
        stuckTarget = null;
        stuckDuty = null;
    }

    /** The zone the guard must keep to now; null while it follows someone, patrols for the base mod or has no duty. */
    public @Nullable DutyZone activeZone(Guard guard) {
        dutyZoneActive = false;
        if (guard.isPatrolling() || !(guard.level() instanceof ServerLevel level)) return null;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Follow follow = follow(guard, duty);
        if (follow == Follow.FOLLOWING) return null;
        if (follow == Follow.HOLDING) {
            if (holdSpot == null) holdSpot = guard.blockPosition();
            return DutyZone.spot(level.dimension(), holdSpot);
        }
        if (awaySpot != null) return DutyZone.spot(level.dimension(), awaySpot);
        // A stuck guard holds where it gave up, as a guard on a post there; at each retry it gets its own zone back.
        if (stuckSpot != null && stuck.holds(level.getGameTime())) return DutyZone.spot(level.dimension(), stuckSpot);
        DutyZone zone = DutyZone.of(duty, GarrisonData.get(level.getServer()))
                .filter(z -> z.dimension().equals(level.dimension())).orElse(null);
        // A guard without a zone (a stray) that answers a call goes from where it stands, and the call is its zone while it lasts.
        if (zone == null && help != null && help(guard) != null) return DutyZone.spot(level.dimension(), helpStart());
        dutyZoneActive = zone != null;
        return zone;
    }

    public boolean mayTarget(Guard guard, DutyZone zone, LivingEntity target) {
        if (retreat.cornersMe(target)) return true;
        HelpCall call = help(guard);
        if (call != null && target.getUUID().equals(call.threat())) return true;
        double toZone = zone.distance(target.blockPosition());
        if (LeashMath.mayTarget(toZone, zone.chaseLimit(), weaponReach(guard), guard.distanceTo(target))) return true;
        // A mounted guard rides away between charges: that is part of the attack, not leaving the post.
        // Whoever attacks it at close range is fought wherever that is: it must not stand there and take the hits.
        if (!guard.isPassenger()) return false;
        return MountTargets.attackedBy(guard, target) || target == guard.getTarget()
                && LeashMath.mayKeepFighting(toZone, zone.chaseLimit(), weaponReach(guard), GarrisonConfig.MOUNTED_FIGHT_ROOM.get());
    }

    static boolean holdsRanged(Guard guard) {
        return MainHandMeal.effectiveMainHand(guard).getItem() instanceof BowItem || holdsCrossbow(guard);
    }

    /** Also while the guard eats and its weapon is stowed: a meal must not shorten its reach. */
    private static boolean holdsCrossbow(Guard guard) {
        return MainHandMeal.effectiveMainHand(guard).getItem() instanceof CrossbowItem || guard.getOffhandItem().getItem() instanceof CrossbowItem;
    }

    static double weaponReach(Guard guard) {
        if (MainHandMeal.effectiveMainHand(guard).getItem() instanceof BowItem) return BOW_REACH;
        if (holdsCrossbow(guard)) {
            return ShotAim.effectiveCrossbowRange(GuardConfig.COMMON.guardCrossbowAttackRadius.get(),
                    GarrisonConfig.CROSSBOW_RANGE.get());
        }
        return MELEE_REACH;
    }

    /** Runs before the guard's own tick, when its chunk is fully loaded. */
    void tick(Guard guard, ServerLevel level) {
        GarrisonData data = GarrisonData.get(level.getServer());
        boolean first = !ticked;
        ticked = true;
        if (due(guard, 100)) Mounts.ensureModifiers(guard);
        // Give-ups live here, not only in the goals: a goal that is blocked or never chosen must not leave a stale wish.
        MountGoal.expire(guard, this);
        RemountGoal.expire(guard);

        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        // Saved before the ownership model: migrated once, before anything else (the result has the current version).
        if (duty.modelVersion() < GuardDuty.MODEL_VERSION) migrate(guard, duty, data);
        if (due(guard, VALIDATE_INTERVAL)) endRevokedFollow(guard, data);
        duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (duty.membership().pendingVillage() && (first || due(guard, SEARCH_INTERVAL))) {
            duty = resolvePendingVillage(guard, duty, level);
        }
        if (duty != validated || due(guard, VALIDATE_INTERVAL)) {
            GuardDuty repaired = unassigned(repair(duty, guard, level, data), guard, data);
            if (!repaired.equals(duty)) {
                duty = repaired;
                GuardDuties.set(guard, duty);
            }
            validated = duty;
        }
        if (!homeRepaired && (first || due(guard, HOME_REPAIR_INTERVAL)) && Homes.repairReady(guard)) {
            homeRepaired = true;
            Optional<GlobalPos> fixed = Homes.repair(guard);
            if (fixed.isPresent()) {
                duty = guard.getData(ModAttachments.GUARD_DUTY).withHome(fixed);
                GuardDuties.set(guard, duty);
            }
        }
        if (duty.role() == GuardRole.UNASSIGNED && (first || due(guard, SEARCH_INTERVAL))) {
            duty = adoptSettlement(guard, duty, level, data);
        }
        // A village guard cannot follow (a legacy follow, or one started through the base route): it stops and keeps
        // its home, without a message.
        if ((guard.isFollowing() || duty.leader().isPresent()) && duty.owner().isEmpty() && Memberships.isMember(data, duty)) {
            GuardOrders.endVillageFollow(guard);
            duty = guard.getData(ModAttachments.GUARD_DUTY);
        }

        // A dropped lead or a dismount (boat, minecart, any vehicle) may have left the guard far away: check the away rule.
        boolean leashed = guard.isLeashed();
        // Riding its own horse is not "passenger": being unseated must not trigger the away check. A boat or cart still does.
        boolean ownMount = Mounts.ridesOwnMount(guard) || Seats.isGunner(guard);
        if (ownMount && guard.getVehicle() != null) ownMountVehicleId = guard.getVehicle().getId();
        boolean onFormerMount = guard.getVehicle() != null && guard.getVehicle().getId() == ownMountVehicleId;
        if (!guard.isPassenger()) ownMountVehicleId = -1;
        boolean passenger = guard.isPassenger() && !ownMount && !onFormerMount;
        // A player led the pair away: the lead on the guard's own horse was dropped while the guard stayed on it.
        boolean horseLeashed = ownMount && guard.getVehicle() instanceof Mob horse && horse.isLeashed();
        if (wasLeashed && !leashed || wasPassenger && !passenger || wasHorseLeashed && ownMount && !horseLeashed) checkDistance = true;
        wasLeashed = leashed;
        wasPassenger = passenger;
        wasHorseLeashed = horseLeashed;

        Follow follow = follow(guard, duty);
        if (follow == Follow.HOLDING) {
            // The leader is offline or elsewhere: hold for a while, then give the guard back to its duty.
            if (++holdTicks >= GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS.get()) {
                GuardOrders.endUntrustedFollow(guard);
                holdTicks = 0;
                follow = follow(guard, guard.getData(ModAttachments.GUARD_DUTY));
            }
        } else {
            holdTicks = 0;
        }
        if (follow != Follow.HOLDING) holdSpot = null;
        if (stuck.stuck()) {
            if (stuckDuty == null) stuckDuty = duty; // loaded from a save
            // Following, or any other assignment (an order, a repair after a deletion), clears the flag.
            if (follow != Follow.NONE || !sameTarget(duty, stuckDuty)) clearStuck();
        }
        if (follow == Follow.NONE) {
            // Underway only counts for the assignment it was saved with: the territory may be gone since then.
            boolean walkingOn = underway && walksToZone(duty);
            if (first && !walkingOn || wasFollowing) checkDistance = true;
            dismissed = wasFollowing || settlePending;
            if (awayDuty != null && !sameAssignment(duty, awayDuty)) {
                clearAway();
                // A released guard settles here; a newly assigned one sets out for its new place.
                checkDistance = duty.role() == GuardRole.HOME;
            }
            if (awaySpot != null) releaseIfBack(guard, duty, level, data);
            boolean waitingToRetry = settlePending && !wasFollowing && !due(guard, HOME_REPAIR_INTERVAL);
            if (!guard.isPatrolling() && !waitingToRetry) settleIfStranded(guard, duty, level, data, dismissed);
        } else {
            clearAway();
        }
        wasFollowing = follow != Follow.NONE;
        if (follow != Follow.NONE) endHelp();
        underway = follow == Follow.NONE && awaySpot == null && !checkDistance && walksToZone(duty);
        updateReturning(guard);
        GuardDuty current = guard.getData(ModAttachments.GUARD_DUTY);
        pushMountChange(guard, level);
        if (!current.equals(rosterDuty) || Seats.ridesLinkedMount(guard) != rosterMounted
                || due(guard, GarrisonConfig.ROSTER_UPDATE_TICKS.get())) Rosters.update(guard);
    }

    /** An open guard or board screen shows "ordered to mount" and "mounted": push a fresh view when either changed. */
    private void pushMountChange(Guard guard, ServerLevel level) {
        boolean ordered = Seats.mountOrdered(guard);
        boolean mounted = Seats.ridesLinkedMount(guard);
        if (ordered == shownOrdered && mounted == shownMounted) return;
        shownOrdered = ordered;
        shownMounted = mounted;
        var server = level.getServer();
        io.github.linusx1402.garrison.network.OrdersSync.pushViews(server,
                io.github.linusx1402.garrison.settlement.Memberships.actingSettlement(GarrisonData.get(server), guard)
                        .map(io.github.linusx1402.garrison.model.Settlement::id).orElse(null), guard.getId(), null);
    }

    /**
     * A follow whose leader is not the commander only lasts while the commander still trusts that leader (personal
     * guards). A member of a settlement follows only while its leader still may give the follow order under the settlement
     * rule, the guard's own player included. Trust removal ends it at once for loaded guards; this catches guards that
     * were unloaded at that moment.
     */
    public static void endRevokedFollow(Guard guard, GarrisonData data) {
        if (!guard.isFollowing()) return;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (duty.leader().isEmpty()) return;
        UUID leader = duty.leader().get();
        if (io.github.linusx1402.garrison.command.Authority.kindOf(data, duty) == io.github.linusx1402.garrison.model.GuardKind.SETTLEMENT_OWNED) {
            if (!io.github.linusx1402.garrison.rules.CommandPolicy.Order.FOLLOW.in(
                    io.github.linusx1402.garrison.command.Authority.allowedFor(data, leader, duty))) {
                GuardOrders.endUntrustedFollow(guard);
            }
            return;
        }
        if (duty.commander().isEmpty() || duty.commander().equals(duty.leader())) return;
        if (!data.standing(duty.commander().get()).trusts(leader)) {
            GuardOrders.endUntrustedFollow(guard);
        }
    }

    private static boolean hasTerritoryRole(GuardDuty duty) {
        return duty.role() == GuardRole.AREA || duty.role() == GuardRole.POST || duty.role() == GuardRole.PATROL;
    }

    /** An assigned guard that walks to its zone however far it is: a territory role or a camp role. */
    private static boolean walksToZone(GuardDuty duty) {
        return hasTerritoryRole(duty) || duty.role().isCamp();
    }

    /**
     * A camp guard keeps its role while its owner's camp exists and it is a personal guard (owned, no settlement); a
     * missing owner or camp, or a membership, sends it HOME to its stored home (the camp centre the order set). A post
     * guard whose post is gone, or a route guard whose route is gone or too short, guards the camp area. A territory reference never belongs to a camp role; a route reference only to CAMP_ROUTE.
     */
    private static GuardDuty repairCamp(GuardDuty duty, GarrisonData data) {
        Optional<io.github.linusx1402.garrison.model.Camp> camp = duty.owner().flatMap(data::camp);
        GuardDuty cleared = duty.withTerritoryId(Optional.empty()).withRouteId(Optional.empty());
        // A route guard keeps its route id while the camp still has that route with two points; else it guards the camp area.
        boolean routeOk = duty.role() == GuardRole.CAMP_ROUTE && camp.isPresent()
                && duty.routeId().flatMap(camp.get()::route).filter(r -> r.points().size() >= 2).isPresent();
        if (routeOk) cleared = cleared.withRouteId(duty.routeId());
        // Without a stored home (a hand-made duty), the camp centre is the place to fall back to.
        if (cleared.home().isEmpty() && camp.isPresent()) cleared = cleared.withHome(Optional.of(camp.get().centre()));
        if (camp.isEmpty() || Memberships.isMember(data, duty)) {
            return cleared.withRole(GuardRole.HOME).withPostId(Optional.empty());
        }
        if (duty.role() == GuardRole.CAMP_POST && duty.postId().flatMap(camp.get()::post).isEmpty()) {
            return cleared.withRole(GuardRole.CAMP).withPostId(Optional.empty());
        }
        if (duty.role() == GuardRole.CAMP_ROUTE && !routeOk) {
            return cleared.withRole(GuardRole.CAMP).withPostId(Optional.empty());
        }
        if (duty.role() == GuardRole.CAMP || duty.role() == GuardRole.CAMP_ROUTE) return cleared.withPostId(Optional.empty());
        return cleared;
    }

    /** Spreads periodic work of different guards over different ticks. */
    private static boolean due(Guard guard, int interval) {
        return (guard.tickCount + guard.getId()) % interval == 0;
    }

    private static GlobalPos centre(Settlement settlement) {
        return GlobalPos.of(settlement.dimension(), settlement.center());
    }

    private static void migrate(Guard guard, GuardDuty duty, GarrisonData data) {
        DutyMigration.Result result = DutyMigration.migrate(duty, DutyMigration.live(data), Rosters.now(guard.level().getServer()));
        LOGGER.debug("Guard {} migrated to the ownership model by {}: {} -> {}", guard.getUUID(), result.rule(), duty, result.duty());
        GuardDuties.set(guard, result.duty());
    }

    /**
     * A worldgen village guard whose village was not registered when it spawned: once the village is found (the usual
     * detection rules: autoDetectVillages, dissolved marks, the no-village cache) it joins it and, while it has no duty,
     * gets a home at its centre. Until then it is a stray. It joins whatever kind of settlement holds the spot (a village,
     * or a board settlement there), and only while that settlement is below its cap; a full one leaves it pending, and it
     * tries again on the next search.
     */
    public static GuardDuty resolvePendingVillage(Guard guard, GuardDuty duty, ServerLevel level) {
        Optional<Settlement> found = SettlementDetector.findOrRegister(level, guard.blockPosition());
        if (found.isEmpty()) return duty;
        if (!Caps.settlementRoom(GarrisonData.get(level.getServer()), found.get())) return duty;
        GuardDuty next = Memberships.joined(duty, found.get().id(), Rosters.now(level.getServer()));
        if (next.role() == GuardRole.UNASSIGNED) next = next.withRole(GuardRole.HOME).withHome(Optional.of(centre(found.get())));
        GuardDuties.set(guard, next);
        return next;
    }

    /**
     * A guard without a duty settles: a member at its own settlement's centre (no position lookup), an owned non-member
     * at the settlement it stands in (a place, not a membership: a converted villager settles at its village). A pending
     * village guard waits for its village; a stray adopts nothing (it wanders, and StrayDriftGoal may make it join a village).
     */
    private static GuardDuty adoptSettlement(Guard guard, GuardDuty duty, ServerLevel level, GarrisonData data) {
        Optional<Settlement> found = Memberships.settlementOf(data, duty);
        if (found.isEmpty()) {
            if (duty.owner().isEmpty() || duty.membership().pendingVillage()) return duty;
            found = SettlementDetector.findOrRegister(level, guard.blockPosition());
        }
        if (found.isEmpty()) return duty;
        GuardDuty home = duty.withRole(GuardRole.HOME).withHome(Optional.of(centre(found.get())));
        GuardDuties.set(guard, home);
        return home;
    }

    /**
     * The duty after a dissolve outcome, for a guard that loads after its settlement was dissolved. A stray stops
     * following and the base-mod patrol here; the caller writes the duty. {@code centre} is only read for PERSONAL.
     */
    private static GuardDuty dissolved(Guard guard, GuardDuty duty, DissolveRule.Outcome outcome, @Nullable GlobalPos centre) {
        if (outcome == DissolveRule.Outcome.STRAY) {
            guard.setFollowing(false);
            guard.setPatrolling(false);
            return SettlementService.outcomeDuty(duty, outcome, null);
        }
        return SettlementService.outcomeDuty(duty, outcome, centre);
    }

    /**
     * An unassign decided while this guard was unloaded ({@code OfflineUnassign}): applied once on the duty the repair
     * left, after a dissolve outcome. The record is dropped first, so the roster never flips back.
     */
    private static GuardDuty unassigned(GuardDuty duty, Guard guard, GarrisonData data) {
        if (data.pendingUnassign(guard.getUUID()).isEmpty()) return duty;
        data.removePendingUnassign(guard.getUUID());
        if (guard.isFollowing()) {
            guard.setFollowing(false);
            guard.setPatrolling(false);
            of(guard).followRevoked();
        }
        return duty.withRole(GuardRole.HOME).withLeader(Optional.empty()).withTerritoryId(Optional.empty())
                .withPostId(Optional.empty()).withRouteId(Optional.empty());
    }

    /**
     * Drops references to deleted settlements, territories and posts, keeps invariant I1 (a guard with a territory role
     * is a member of that territory's settlement) and makes sure an assigned guard has a home to fall back to.
     */
    private static GuardDuty repair(GuardDuty duty, Guard guard, ServerLevel level, GarrisonData data) {
        // The settlement is gone (dissolved while the guard was unloaded): the outcome the dissolve saved for it wins;
        // without one the same rule decides now (DissolveRule.fallback).
        Optional<DissolveOutcome> saved = data.dissolveOutcome(guard.getUUID());
        if (saved.isPresent()) {
            data.removeDissolveOutcome(guard.getUUID());
            if (Memberships.isMemberOf(duty, saved.get().settlement()) && Memberships.settlementOf(data, duty).isEmpty()) {
                LOGGER.debug("Guard {} applies the dissolve of settlement {}: {}", guard.getUUID(), saved.get().settlement(), saved.get().outcome());
                return dissolved(guard, duty, saved.get().outcome(), saved.get().centre());
            }
        }
        if (duty.membership().isMember() && Memberships.settlementOf(data, duty).isEmpty()) {
            UUID gone = duty.membership().settlement().get();
            int personal = duty.owner().map(o -> (int) data.personalGuards(o).stream()
                    .filter(e -> !e.guard().equals(guard.getUUID())).count()).orElse(0);
            DissolveRule.Outcome outcome = DissolveRule.fallback(duty.owner().isPresent(), personal, SettlementCaps.personalCap());
            LOGGER.debug("Guard {} leaves settlement {}, which is gone, without a saved outcome: {}", guard.getUUID(), gone, outcome);
            if (outcome == DissolveRule.Outcome.STRAY) return dissolved(guard, duty, outcome, null);
            // Personal: it leaves and keeps its owner; a tombstone below may still send it home to the old centre.
            duty = Memberships.left(duty);
        }
        if (duty.role() == GuardRole.UNASSIGNED) return duty;
        // A camp role depends on the owner's camp only, never on territories or settlements (M4-S2).
        if (duty.role().isCamp()) duty = repairCamp(duty, data);
        GuardRole role = duty.role();
        Optional<Territory> territory = duty.territoryId().flatMap(data::territory);
        if (hasTerritoryRole(duty)) {
            if (territory.isEmpty()) {
                // Deleted while this guard was unloaded: the tombstone wins over any older home, as for loaded guards.
                Optional<Tombstone> gone = duty.territoryId().flatMap(data::tombstone);
                if (gone.isPresent()) {
                    GlobalPos centre = data.settlement(gone.get().settlementId()).map(DutyState::centre)
                            .orElse(gone.get().centre());
                    return duty.withRole(GuardRole.HOME).withHome(Optional.of(centre)).withTerritoryId(Optional.empty())
                            .withPostId(Optional.empty()).withRouteId(Optional.empty());
                }
                duty = duty.withRole(GuardRole.HOME).withTerritoryId(Optional.empty()).withPostId(Optional.empty())
                        .withRouteId(Optional.empty());
            } else if (role == GuardRole.POST
                    && duty.postId().flatMap(id -> DutyZone.post(territory.get(), id)).isEmpty()) {
                duty = duty.withRole(GuardRole.AREA).withPostId(Optional.empty());
            }
        }
        // A camp route guard has no territory by design; repairCamp above already validated its route id.
        if (duty.role() != GuardRole.CAMP_ROUTE && duty.routeId().isPresent() && (territory.isEmpty() || territory.get().route(duty.routeId().get()).isEmpty())) {
            duty = duty.withRouteId(Optional.empty());
        }
        Optional<Settlement> territorySettlement = territory.flatMap(t -> data.settlement(t.settlementId()));
        if (hasTerritoryRole(duty) && territorySettlement.isPresent()) {
            Settlement owner = territorySettlement.get();
            Optional<Settlement> member = Memberships.settlementOf(data, duty);
            if (member.isEmpty()) {
                // I1: an assigned non-member (a legacy or test state) joins the territory's settlement.
                LOGGER.debug("Guard {} with a territory role joins settlement {} (I1)", guard.getUUID(), owner.id());
                duty = Memberships.joined(duty, owner.id(), Rosters.now(level.getServer()));
            } else if (!member.get().id().equals(owner.id())) {
                // I1: a member of another settlement cannot keep this assignment; it goes home to its own settlement.
                LOGGER.debug("Guard {} of settlement {} loses its assignment in settlement {} (I1)", guard.getUUID(),
                        member.get().id(), owner.id());
                return duty.withRole(GuardRole.HOME).withHome(Optional.of(centre(member.get())))
                        .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty());
            }
        }
        if (duty.home().isPresent()) return duty;
        GlobalPos here = GlobalPos.of(level.dimension(), Homes.groundSpot(guard).orElseGet(guard::blockPosition));
        if (duty.role() == GuardRole.STAY) return duty.withHome(Optional.of(here));
        GlobalPos home = Memberships.settlementOf(data, duty).or(() -> territorySettlement)
                .or(() -> SettlementDetector.findOrRegister(level, guard.blockPosition()))
                .map(DutyState::centre).orElse(here);
        return duty.withHome(Optional.of(home));
    }

    private static Follow follow(Guard guard, GuardDuty duty) {
        if (!guard.isFollowing()) return Follow.NONE;
        if (duty.leader().isPresent()) {
            return guard.level().getPlayerByUUID(duty.leader().get()) != null ? Follow.FOLLOWING : Follow.HOLDING;
        }
        // Without a leader this is a base mod follow, whose owner disappears once Hero of the Village runs out.
        return guard.getOwner() != null ? Follow.FOLLOWING : Follow.NONE;
    }

    /** Home guards settle where they were left; assigned guards wait there. */
    private void settleIfStranded(Guard guard, GuardDuty duty, ServerLevel level, GarrisonData data, boolean dismissed) {
        DutyZone zone = DutyZone.of(duty, data).orElse(null);
        if (zone == null) return;
        boolean otherDimension = !zone.dimension().equals(level.dimension());
        BlockPos here = guard.blockPosition();
        if (awaySpot == null && (otherDimension
                || checkDistance && zone.returnDistance(here) > GarrisonConfig.MAX_RETURN_DISTANCE.get())) {
            // Only a guard that was just dismissed takes its new surroundings as home. One moved by someone else
            // (lead, boat, portal) keeps the commander's order and counts as away.
            if (duty.role() == GuardRole.HOME && dismissed) {
                Optional<BlockPos> ground = Homes.groundSpot(guard);
                if (ground.isEmpty()) {
                    // No floor (over water, no ground below): keep the old home and try again while still stranded.
                    settlePending = true;
                    return;
                }
                settlePending = false;
                GuardDuties.set(guard, duty.withHome(Optional.of(GlobalPos.of(level.dimension(), ground.get()))));
            } else {
                awaySpot = here;
                awayDuty = duty;
                clearStuck(); // waiting as away is a different state; it starts afresh when brought back
            }
        }
        checkDistance = false;
        settlePending = false;
    }

    /** An away guard that was brought back into range goes back to its normal zone. */
    private void releaseIfBack(Guard guard, GuardDuty duty, ServerLevel level, GarrisonData data) {
        DutyZone zone = DutyZone.of(duty, data).orElse(null);
        if (zone != null && zone.dimension().equals(level.dimension())
                && zone.returnDistance(guard.blockPosition()) <= GarrisonConfig.MAX_RETURN_DISTANCE.get()) {
            clearAway();
        }
    }

    private void clearAway() {
        awaySpot = null;
        awayDuty = null;
    }

    /** The home only counts for a guard whose duty is its home: moving the home of a posted guard changes no assignment. */
    private static boolean sameAssignment(GuardDuty a, GuardDuty b) {
        return a.role() == b.role() && a.territoryId().equals(b.territoryId())
                && a.postId().equals(b.postId()) && (walksToZone(a) || a.home().equals(b.home()));
    }

    private static boolean sameTarget(GuardDuty a, GuardDuty b) {
        return sameAssignment(a, b) && a.routeId().equals(b.routeId());
    }

    private void updateReturning(Guard guard) {
        DutyZone zone = activeZone(guard);
        double distance = zone == null ? 0 : zone.distance(guard.blockPosition());
        if (distance <= 0) {
            returning = false;
        } else if (LeashMath.beyondLeash(distance, zone.chaseLimit())) {
            returning = true;
        }
    }

    /**
     * Writes nothing for guards that are neither underway nor stuck, so a guard from an older save is checked as
     * before. Every field is optional: a state saved before the stuck flag existed loads as not stuck.
     */
    public static final class Serializer implements IAttachmentSerializer<DutyState> {
        @Override
        public DutyState read(IAttachmentHolder holder, ValueInput input) {
            DutyState state = new DutyState();
            state.underway = input.getBooleanOr("underway", false);
            state.holdTicks = Math.max(0, input.getIntOr("hold_ticks", 0));
            Optional<BlockPos> spot = input.read("stuck_spot", BlockPos.CODEC);
            if (input.getBooleanOr("stuck", false) && spot.isPresent()) {
                state.stuck.restore(input.getLongOr("stuck_retry_at", 0L));
                state.stuckSpot = spot.get();
                state.stuckTarget = input.read("stuck_target", UUIDUtil.CODEC).orElse(null);
            }
            return state;
        }

        @Override
        public boolean write(DutyState state, ValueOutput output) {
            boolean stuck = state.stuck.stuck() && state.stuckSpot != null;
            if (!state.underway && !stuck && state.holdTicks == 0) return false;
            if (state.underway) output.putBoolean("underway", true);
            if (state.holdTicks > 0) output.putInt("hold_ticks", state.holdTicks);
            if (stuck) {
                output.putBoolean("stuck", true);
                output.putLong("stuck_retry_at", state.stuck.retryAt());
                output.store("stuck_spot", BlockPos.CODEC, state.stuckSpot);
                if (state.stuckTarget != null) output.store("stuck_target", UUIDUtil.CODEC, state.stuckTarget);
            }
            return true;
        }
    }
}
