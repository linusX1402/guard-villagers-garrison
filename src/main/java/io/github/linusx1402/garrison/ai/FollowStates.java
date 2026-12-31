package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/** The follow state of a guard for one viewer (what the Follow / Unfollow card shows). Derived live, never saved. */
public final class FollowStates {
    private FollowStates() {}

    public static FollowState of(Guard guard, ServerPlayer viewer) {
        // A pair follows as one: the driver holds the order, the back rider shows the driver's state.
        Guard source = Seats.driverOf(guard);
        GuardDuty duty = source.getData(ModAttachments.GUARD_DUTY);
        return of(source.isFollowing(), duty.leader(), DutyState.isHoldingForLeader(source), source.getOwner() != null, viewer.getUUID());
    }

    /**
     * The pure mapping. {@code holding}: the leader is not present in the guard's level. {@code baseOwnerPresent}: the
     * base mod's owner of a follow without a leader (it disappears once Hero of the Village runs out, which ends the follow).
     */
    public static FollowState of(boolean following, Optional<UUID> leader, boolean holding, boolean baseOwnerPresent, UUID viewer) {
        if (!following) return FollowState.NONE;
        if (leader.isEmpty()) return baseOwnerPresent ? FollowState.FOLLOWING_OTHER : FollowState.NONE;
        if (!leader.get().equals(viewer)) return FollowState.FOLLOWING_OTHER;
        return holding ? FollowState.HOLDING_FOR_YOU : FollowState.FOLLOWING_YOU;
    }
}
