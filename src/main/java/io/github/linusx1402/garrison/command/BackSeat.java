package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * What changes for a guard that has just taken the back seat of a two-seat mount. It gives up its own post, route or area
 * (through {@link GuardDuties}, like any order), so it has no duty after it gets off; behind a player it counts as
 * following that player, as Follow does.
 */
public final class BackSeat {
    private BackSeat() {}

    /** Call right after the guard sat down, with whoever sits in front of it. */
    public static void boarded(Guard guard, Entity front) {
        DutyState.of(guard).orderGiven();
        guard.setFollowing(false);
        guard.setPatrolling(false);
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<java.util.UUID> leader = front instanceof Player player ? Optional.of(player.getUUID()) : Optional.empty();
        duty = duty.withRole(GuardRole.HOME).withTerritoryId(Optional.empty()).withPostId(Optional.empty())
                .withRouteId(Optional.empty()).withLeader(leader);
        GuardDuties.set(guard, duty);
        if (leader.isPresent()) guard.setFollowing(true);
    }
}
