package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Optional;

/**
 * What a hand-over between the two guards of a camel moves: the assignment (role, leader, territory, post, route, home).
 * Owner and membership are the guard's own and stay. The receiver gets all of it, the giver is left with none, so a post
 * never has two holders and never none.
 */
public final class HandOver {
    private HandOver() {}

    /** The assignment of a guard that rides along without a duty (the same shape as a back seat guard's). */
    public static GuardDuty cleared(GuardDuty duty) {
        return duty.withRole(GuardRole.HOME).withLeader(Optional.empty()).withTerritoryId(Optional.empty())
                .withPostId(Optional.empty()).withRouteId(Optional.empty()).withHome(Optional.empty());
    }

    /** {@code to} with the assignment of {@code from}. */
    public static GuardDuty received(GuardDuty from, GuardDuty to) {
        return to.withRole(from.role()).withLeader(from.leader()).withTerritoryId(from.territoryId())
                .withPostId(from.postId()).withRouteId(from.routeId()).withHome(from.home());
    }
}
