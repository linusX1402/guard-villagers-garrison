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

    /**
     * Who may sit behind whom (Round 2, rule B): both are members of the same settlement (owners may differ), or both
     * belong to none and have the same owner. A pending village guard counts as no member, compared as it is: pending
     * only goes with pending. A personal guard outside the settlement never joins a member.
     */
    public static boolean compatible(GuardDuty a, GuardDuty b) {
        Optional<java.util.UUID> sa = a.membership().settlement();
        Optional<java.util.UUID> sb = b.membership().settlement();
        if (sa.isPresent() || sb.isPresent()) return sa.equals(sb);
        return a.owner().equals(b.owner()) && a.membership().pendingVillage() == b.membership().pendingVillage();
    }

    /**
     * Whether the driver's duty may pass to the receiver (rule B2). Settlement duties (post, route, area) need the same
     * settlement; a camp duty the same owner; following a player only if that player may command the receiver; anything
     * else (stay, home) the seat rule. Otherwise the receiver stays at its spot and the old duty ends.
     */
    public static boolean passes(GuardDuty from, GuardDuty to, boolean leaderMayCommandReceiver) {
        if (from.leader().isPresent() && !leaderMayCommandReceiver) return false;
        boolean sameSettlement = from.membership().settlement().isPresent()
                && from.membership().settlement().equals(to.membership().settlement());
        boolean sameOwner = from.owner().isPresent() && from.owner().equals(to.owner());
        if (from.role().isCamp()) return sameOwner;
        if (from.territoryId().isPresent() || from.postId().isPresent() || from.routeId().isPresent()) return sameSettlement;
        return compatible(from, to);
    }

    /** A receiver that may not take the duty: it stays where it is and has no other assignment. */
    public static GuardDuty staying(GuardDuty to, net.minecraft.core.GlobalPos spot) {
        return to.withRole(GuardRole.STAY).withLeader(Optional.empty()).withTerritoryId(Optional.empty())
                .withPostId(Optional.empty()).withRouteId(Optional.empty()).withHome(Optional.of(spot));
    }

    /** {@code to} with the assignment of {@code from}. */
    public static GuardDuty received(GuardDuty from, GuardDuty to) {
        return to.withRole(from.role()).withLeader(from.leader()).withTerritoryId(from.territoryId())
                .withPostId(from.postId()).withRouteId(from.routeId()).withHome(from.home());
    }
}
