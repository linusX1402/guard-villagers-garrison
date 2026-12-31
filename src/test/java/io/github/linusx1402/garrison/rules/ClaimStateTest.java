package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ClaimStateTest {
    @Test
    void ownedWinsOverEverything() {
        assertEquals(ClaimState.OWNED, ClaimState.of(true, true, false, 99, 1, 0, 5, false));
    }

    @Test
    void anAbandonedSettlementWithAWhitelistIsClosedToOthersEvenWithRankAndEmeralds() {
        assertEquals(ClaimState.WHITELIST_ONLY, ClaimState.of(false, true, true, 0, 3, 64, 5, false));
    }

    @Test
    void aWhitelistedPlayerClaimsLikeAnyoneElse() {
        assertEquals(ClaimState.OK, ClaimState.of(false, false, true, 0, 3, 64, 5, false));
        assertEquals(ClaimState.NO_RANK, ClaimState.of(false, false, false, 0, 3, 64, 5, false));
        assertEquals(ClaimState.LIMIT, ClaimState.of(false, false, true, 3, 3, 64, 5, false));
        assertEquals(ClaimState.NO_EMERALDS, ClaimState.of(false, false, true, 0, 3, 1, 5, false));
    }

    @Test
    void onlyAnOwnedSettlementHasAPlayersPage() {
        assertFalse(ClaimState.hasPlayersPage(ClaimState.WHITELIST_ONLY));
        assertTrue(ClaimState.hasPlayersPage(ClaimState.OWNED));
    }
}
