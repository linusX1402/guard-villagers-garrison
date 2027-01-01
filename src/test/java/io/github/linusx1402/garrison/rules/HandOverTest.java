package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Round 2 rule B (who may sit behind whom) and B2 (what the driver's duty does on a hand-over). */
class HandOverTest {
    private static final UUID A = new UUID(1, 1);
    private static final UUID B = new UUID(2, 2);
    private static final UUID VILLAGE = new UUID(3, 3);
    private static final UUID OTHER_VILLAGE = new UUID(4, 4);

    private static GuardDuty guard(UUID owner, Membership membership) {
        GuardDuty duty = GuardDuty.UNASSIGNED.withMembership(membership);
        return owner == null ? duty : duty.withCommander(Optional.of(owner));
    }

    private static Membership member(UUID settlement) {
        return Membership.NONE.joined(settlement, 0L);
    }

    @Test
    void sameSettlementAndOtherOwnerMaySit() {
        assertTrue(HandOver.compatible(guard(A, member(VILLAGE)), guard(B, member(VILLAGE))));
    }

    @Test
    void otherSettlementMayNot() {
        assertFalse(HandOver.compatible(guard(A, member(VILLAGE)), guard(A, member(OTHER_VILLAGE))));
    }

    @Test
    void bothNoneAndSameOwnerMaySit() {
        assertTrue(HandOver.compatible(guard(A, Membership.NONE), guard(A, Membership.NONE)));
    }

    @Test
    void bothNoneAndOtherOwnerMayNot() {
        assertFalse(HandOver.compatible(guard(A, Membership.NONE), guard(B, Membership.NONE)));
    }

    @Test
    void memberAndPersonalGuardMayNotInEitherOrder() {
        assertFalse(HandOver.compatible(guard(A, member(VILLAGE)), guard(A, Membership.NONE)));
        assertFalse(HandOver.compatible(guard(A, Membership.NONE), guard(A, member(VILLAGE))));
    }

    @Test
    void pendingOnlyGoesWithPending() {
        assertTrue(HandOver.compatible(guard(null, Membership.PENDING_VILLAGE), guard(null, Membership.PENDING_VILLAGE)));
        assertFalse(HandOver.compatible(guard(null, Membership.PENDING_VILLAGE), guard(null, Membership.NONE)));
        assertFalse(HandOver.compatible(guard(null, Membership.PENDING_VILLAGE), guard(null, member(VILLAGE))));
    }

    @Test
    void postPassesToAFellowMemberOnly() {
        GuardDuty post = guard(A, member(VILLAGE)).withRole(GuardRole.POST).withPostId(Optional.of(new UUID(9, 9)));
        assertTrue(HandOver.passes(post, guard(B, member(VILLAGE)), true));
        assertFalse(HandOver.passes(post, guard(B, member(OTHER_VILLAGE)), true));
    }

    @Test
    void campDutyNeedsTheSameOwner() {
        GuardDuty camp = guard(A, Membership.NONE).withRole(GuardRole.CAMP);
        assertTrue(HandOver.passes(camp, guard(A, Membership.NONE), true));
        assertFalse(HandOver.passes(camp, guard(B, Membership.NONE), true));
    }

    @Test
    void followingNeedsTheLeaderToCommandTheReceiver() {
        GuardDuty following = guard(A, Membership.NONE).withLeader(Optional.of(A));
        assertTrue(HandOver.passes(following, guard(A, Membership.NONE), true));
        assertFalse(HandOver.passes(following, guard(A, Membership.NONE), false));
    }

    /** A swap of seats during a hold keeps the home the pair goes back to. */
    @org.junit.jupiter.api.Test
    void theHeldHomePassesOnWithTheHold() {
        var held = java.util.Optional.of(net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new net.minecraft.core.BlockPos(5, 64, 5)));
        var from = io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED.withRole(io.github.linusx1402.garrison.model.GuardRole.STAY).withHeldHome(held);
        org.junit.jupiter.api.Assertions.assertEquals(held, HandOver.received(from, io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED).heldHome());
    }
}
