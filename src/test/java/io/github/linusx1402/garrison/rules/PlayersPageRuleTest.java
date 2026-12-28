package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PlayersPageRuleTest {
    @Test
    void onlyAnOwnedSettlementHasAPlayersPage() {
        for (ClaimState claim : ClaimState.values()) {
            assertEquals(claim == ClaimState.OWNED, ClaimState.hasPlayersPage(claim), claim.name());
        }
    }
}
