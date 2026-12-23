package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GuardKindTest {
    private static final UUID P = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID S = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    @Test
    void allFourCombinations() {
        assertEquals(GuardKind.VILLAGE, GuardKind.of(false, true));
        assertEquals(GuardKind.SETTLEMENT_OWNED, GuardKind.of(true, true));
        assertEquals(GuardKind.PERSONAL, GuardKind.of(true, false));
        assertEquals(GuardKind.STRAY, GuardKind.of(false, false));
        for (GuardKind k : GuardKind.values()) {
            assertEquals(k, GuardKind.of(k.isOwned(), k.isMember()), "flags match " + k);
        }
        assertTrue(GuardKind.VILLAGE.isMember());
        assertFalse(GuardKind.VILLAGE.isOwned());
        assertFalse(GuardKind.PERSONAL.isMember());
        assertTrue(GuardKind.PERSONAL.isOwned());
        assertEquals("settlement_owned", GuardKind.SETTLEMENT_OWNED.getSerializedName());
    }

    @Test
    void pendingVillageIsNotYetAMember() {
        GuardDuty pending = GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE);
        assertEquals(GuardKind.STRAY, GuardKind.of(pending));
        assertEquals(GuardKind.PERSONAL, GuardKind.of(pending.withCommander(Optional.of(P))));
    }

    @Test
    void leaderWithoutCommanderIsNotOwned() {
        GuardDuty follower = GuardDuty.UNASSIGNED.withLeader(Optional.of(P));
        assertEquals(Optional.empty(), follower.owner());
        assertEquals(GuardKind.STRAY, GuardKind.of(follower));
        assertEquals(GuardKind.VILLAGE, GuardKind.of(follower.withMembership(Membership.NONE.joined(S, 10))));
    }

    @Test
    void ofDutyMatchesFlags() {
        Membership member = Membership.NONE.joined(S, 42);
        Membership leftWithOrigin = member.withOrigin(Optional.of(S)).left();
        List<GuardDuty> duties = List.of(
                GuardDuty.UNASSIGNED,
                GuardDuty.UNASSIGNED.withCommander(Optional.of(P)),
                GuardDuty.UNASSIGNED.withMembership(member),
                GuardDuty.UNASSIGNED.withCommander(Optional.of(P)).withMembership(member),
                GuardDuty.UNASSIGNED.withLeader(Optional.of(P)).withMembership(member),
                GuardDuty.UNASSIGNED.withCommander(Optional.of(P)).withMembership(leftWithOrigin),
                GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE),
                GuardDuty.UNASSIGNED.withRole(GuardRole.AREA).withTerritoryId(Optional.of(S)).withCommander(Optional.of(P)));
        for (GuardDuty d : duties) {
            boolean owned = d.commander().isPresent();
            boolean memberFlag = d.membership().settlement().isPresent();
            assertEquals(GuardKind.of(owned, memberFlag), GuardKind.of(d), d.toString());
        }
        assertEquals(GuardKind.PERSONAL, GuardKind.of(duties.get(5)), "left keeps origin but is no member");
    }

    @Test
    void membershipHelpers() {
        Membership m = Membership.PENDING_VILLAGE.withOrigin(Optional.of(P)).joined(S, 7);
        assertEquals(Optional.of(S), m.settlement());
        assertEquals(Optional.of(P), m.origin());
        assertEquals(7, m.memberSince());
        assertFalse(m.pendingVillage());
        assertTrue(m.isMember());
        Membership left = m.left();
        assertFalse(left.isMember());
        assertEquals(0, left.memberSince());
        assertEquals(Optional.of(P), left.origin());
        assertFalse(Membership.NONE.isMember());
    }
}
