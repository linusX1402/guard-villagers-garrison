package io.github.linusx1402.garrison.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.rules.HandOver;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PairHandOverTest {
    private static final UUID OWNER = new UUID(1, 1);
    private static final UUID OTHER_OWNER = new UUID(2, 2);
    private static final UUID POST = new UUID(3, 3);
    private static final UUID TERRITORY = new UUID(4, 4);
    private static final UUID ROUTE = new UUID(5, 5);
    private static final UUID LEADER = new UUID(6, 6);

    private static GuardDuty driver() {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(OWNER)).withRole(GuardRole.POST).withTerritoryId(Optional.of(TERRITORY))
                .withPostId(Optional.of(POST)).withRouteId(Optional.of(ROUTE)).withLeader(Optional.of(LEADER));
    }

    private static GuardDuty gunner() {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(OTHER_OWNER)).withRole(GuardRole.HOME);
    }

    @Test
    void theReceiverGetsTheWholeAssignment() {
        GuardDuty to = HandOver.received(driver(), gunner());
        assertEquals(GuardRole.POST, to.role());
        assertEquals(Optional.of(POST), to.postId());
        assertEquals(Optional.of(TERRITORY), to.territoryId());
        assertEquals(Optional.of(ROUTE), to.routeId());
        assertEquals(Optional.of(LEADER), to.leader());
    }

    @Test
    void ownerAndMembershipStayWithTheGuard() {
        GuardDuty to = HandOver.received(driver(), gunner());
        assertEquals(Optional.of(OTHER_OWNER), to.commander());
        assertEquals(gunner().membership(), to.membership());
        GuardDuty from = HandOver.cleared(driver());
        assertEquals(Optional.of(OWNER), from.commander());
    }

    @Test
    void theGiverKeepsNothingSoThereIsOneHolder() {
        GuardDuty from = HandOver.cleared(driver());
        assertTrue(from.postId().isEmpty() && from.territoryId().isEmpty() && from.routeId().isEmpty() && from.leader().isEmpty()
                && from.home().isEmpty());
        assertEquals(GuardRole.HOME, from.role());
        long holders = java.util.stream.Stream.of(from, HandOver.received(driver(), gunner())).filter(d -> d.postId().isPresent()).count();
        assertEquals(1, holders);
    }

    @Test
    void handingBackReturnsTheAssignment() {
        GuardDuty to = HandOver.received(driver(), gunner());
        GuardDuty back = HandOver.received(to, HandOver.cleared(driver()));
        assertEquals(driver(), back);
    }
}
