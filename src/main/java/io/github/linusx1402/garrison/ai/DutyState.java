package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.LeashMath;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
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
 * Per-guard working state shared by the goals and events. Server only. The one thing saved is {@link #underway}:
 * without it a guard that was walking back from far away would look stranded after a reload.
 */
public final class DutyState {
    private static final int VALIDATE_INTERVAL = 20;
    private static final int SEARCH_INTERVAL = 600;
    private static final double BOW_REACH = 15;
    private static final double MELEE_REACH = 3;

    private enum Follow { NONE, FOLLOWING, HOLDING }

    private boolean ticked;
    private @Nullable GuardDuty validated;
    private boolean wasFollowing;
    /** True for the tick after a follow ended: the guard was dismissed, not moved by someone else. */
    private boolean dismissed;
    /** Set when the guard may have been left far from where it belongs. */
    private boolean checkDistance;
    private @Nullable BlockPos holdSpot;
    private @Nullable BlockPos awaySpot;
    private @Nullable GuardDuty awayDuty;
    private boolean returning;
    /** An assigned guard that is not waiting anywhere: it is in its zone or walks there, however far that is. */
    private boolean underway;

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

    /** The zone the guard must keep to now; null while it follows someone, patrols for the base mod or has no duty. */
    public @Nullable DutyZone activeZone(Guard guard) {
        if (guard.isPatrolling() || !(guard.level() instanceof ServerLevel level)) return null;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Follow follow = follow(guard, duty);
        if (follow == Follow.FOLLOWING) return null;
        if (follow == Follow.HOLDING) {
            if (holdSpot == null) holdSpot = guard.blockPosition();
            return DutyZone.spot(level.dimension(), holdSpot);
        }
        if (awaySpot != null) return DutyZone.spot(level.dimension(), awaySpot);
        return DutyZone.of(duty, GarrisonData.get(level.getServer()))
                .filter(zone -> zone.dimension().equals(level.dimension())).orElse(null);
    }

    boolean mayTarget(Guard guard, DutyZone zone, LivingEntity target) {
        return LeashMath.mayTarget(zone.distance(target.blockPosition()), zone.chaseLimit(), weaponReach(guard),
                returning, guard.distanceTo(target));
    }

    private static double weaponReach(Guard guard) {
        if (guard.getMainHandItem().getItem() instanceof BowItem) return BOW_REACH;
        if (guard.isHolding(stack -> stack.getItem() instanceof CrossbowItem)) {
            return GuardConfig.COMMON.guardCrossbowAttackRadius.get();
        }
        return MELEE_REACH;
    }

    /** Runs before the guard's own tick, when its chunk is fully loaded. */
    void tick(Guard guard, ServerLevel level) {
        GarrisonData data = GarrisonData.get(level.getServer());
        boolean first = !ticked;
        ticked = true;

        if (due(guard, VALIDATE_INTERVAL)) endRevokedFollow(guard, data);
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (duty.role() == GuardRole.UNASSIGNED) {
            if (first || due(guard, SEARCH_INTERVAL)) duty = adoptSettlement(guard, duty, level);
        } else if (duty != validated || due(guard, VALIDATE_INTERVAL)) {
            GuardDuty repaired = repair(duty, guard, level, data);
            if (!repaired.equals(duty)) {
                duty = repaired;
                guard.setData(ModAttachments.GUARD_DUTY, duty);
            }
            validated = duty;
        }

        Follow follow = follow(guard, duty);
        if (follow != Follow.HOLDING) holdSpot = null;
        if (follow == Follow.NONE) {
            // Underway only counts for the assignment it was saved with: the territory may be gone since then.
            boolean walkingOn = underway && hasTerritoryRole(duty);
            if (first && !walkingOn || wasFollowing) checkDistance = true;
            dismissed = wasFollowing;
            if (awayDuty != null && !sameAssignment(duty, awayDuty)) {
                clearAway();
                // A released guard settles here; a newly assigned one sets out for its new place.
                checkDistance = duty.role() == GuardRole.HOME;
            }
            if (awaySpot != null) releaseIfBack(guard, duty, level, data);
            if (!guard.isPatrolling()) settleIfStranded(guard, duty, level, data, dismissed);
        } else {
            clearAway();
        }
        wasFollowing = follow != Follow.NONE;
        underway = follow == Follow.NONE && awaySpot == null && !checkDistance && hasTerritoryRole(duty);
        updateReturning(guard);
    }

    /**
     * A follow whose leader is not the commander only lasts while the commander still trusts that leader.
     * Trust removal ends it at once for loaded guards; this catches guards that were unloaded at that moment.
     */
    private static void endRevokedFollow(Guard guard, GarrisonData data) {
        if (!guard.isFollowing()) return;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (duty.commander().isEmpty() || duty.leader().isEmpty() || duty.commander().equals(duty.leader())) return;
        UUID leader = duty.leader().get();
        if (!data.standing(duty.commander().get()).trusts(leader) || !data.standing(leader).commander()) {
            GuardOrders.endUntrustedFollow(guard);
        }
    }

    private static boolean hasTerritoryRole(GuardDuty duty) {
        return duty.role() == GuardRole.AREA || duty.role() == GuardRole.POST || duty.role() == GuardRole.PATROL;
    }

    /** Spreads periodic work of different guards over different ticks. */
    private static boolean due(Guard guard, int interval) {
        return (guard.tickCount + guard.getId()) % interval == 0;
    }

    private static GlobalPos centre(Settlement settlement) {
        return GlobalPos.of(settlement.dimension(), settlement.center());
    }

    private static GuardDuty adoptSettlement(Guard guard, GuardDuty duty, ServerLevel level) {
        Optional<Settlement> found = SettlementDetector.findOrRegister(level, guard.blockPosition());
        if (found.isEmpty()) return duty;
        GuardDuty home = duty.withRole(GuardRole.HOME).withHome(Optional.of(centre(found.get())));
        guard.setData(ModAttachments.GUARD_DUTY, home);
        return home;
    }

    /** Drops references to deleted territories and posts and makes sure there is a home to fall back to. */
    private static GuardDuty repair(GuardDuty duty, Guard guard, ServerLevel level, GarrisonData data) {
        GuardRole role = duty.role();
        Optional<Territory> territory = duty.territoryId().flatMap(data::territory);
        if (hasTerritoryRole(duty)) {
            if (territory.isEmpty()) {
                duty = duty.withRole(GuardRole.HOME).withTerritoryId(Optional.empty()).withPostId(Optional.empty())
                        .withRouteId(Optional.empty());
            } else if (role == GuardRole.POST
                    && duty.postId().flatMap(id -> DutyZone.post(territory.get(), id)).isEmpty()) {
                duty = duty.withRole(GuardRole.AREA).withPostId(Optional.empty());
            }
        }
        if (duty.routeId().isPresent() && (territory.isEmpty() || territory.get().route(duty.routeId().get()).isEmpty())) {
            duty = duty.withRouteId(Optional.empty());
        }
        if (duty.home().isPresent()) return duty;
        GlobalPos here = GlobalPos.of(level.dimension(), guard.blockPosition());
        if (duty.role() == GuardRole.STAY) return duty.withHome(Optional.of(here));
        GlobalPos home = territory.flatMap(t -> data.settlement(t.settlementId()))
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
                guard.setData(ModAttachments.GUARD_DUTY, duty.withHome(Optional.of(GlobalPos.of(level.dimension(), here))));
            } else {
                awaySpot = here;
                awayDuty = duty;
            }
        }
        checkDistance = false;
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

    private static boolean sameAssignment(GuardDuty a, GuardDuty b) {
        return a.role() == b.role() && a.territoryId().equals(b.territoryId())
                && a.postId().equals(b.postId()) && a.home().equals(b.home());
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

    /** Writes nothing for guards that are not underway, so a guard from an older save is checked as before. */
    public static final class Serializer implements IAttachmentSerializer<DutyState> {
        @Override
        public DutyState read(IAttachmentHolder holder, ValueInput input) {
            DutyState state = new DutyState();
            state.underway = input.getBooleanOr("underway", false);
            return state;
        }

        @Override
        public boolean write(DutyState state, ValueOutput output) {
            if (!state.underway) return false;
            output.putBoolean("underway", true);
            return true;
        }
    }
}
