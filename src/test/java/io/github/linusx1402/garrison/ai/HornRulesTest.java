package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardRole;
import org.junit.jupiter.api.Test;

class HornRulesTest {
    @Test
    void seriousNeedsThreeEnemiesOrAStrongOne() {
        assertFalse(HornRules.serious(1, false));
        assertFalse(HornRules.serious(2, false));
        assertTrue(HornRules.serious(3, false));
        assertTrue(HornRules.serious(1, true));
    }

    @Test
    void blowsInAFightUnlessBusyOrCoolingDown() {
        assertTrue(HornRules.mayBlow(true, false, false, true));
        assertFalse(HornRules.mayBlow(false, false, false, true));
        assertFalse(HornRules.mayBlow(true, true, false, true), "retreating or evading");
        assertFalse(HornRules.mayBlow(true, false, true, true), "back seat of a camel");
        assertFalse(HornRules.mayBlow(true, false, false, false), "cooldown");
    }

    @Test
    void fallsBackWhenCloseOrHurtAndBlowsOnlyWithRoom() {
        assertTrue(HornRules.needsFallBack(5.9, false));
        assertTrue(HornRules.needsFallBack(20, true), "hurt a moment ago");
        assertFalse(HornRules.needsFallBack(6.0, false));
        assertTrue(HornRules.mayBlowHere(3.5));
        assertFalse(HornRules.mayBlowHere(3.0));
    }

    @Test
    void onlyEnemiesAfterDefendersOrInSightCount() {
        assertTrue(HornRules.counts(true, false));
        assertTrue(HornRules.counts(false, true));
        assertFalse(HornRules.counts(false, false), "asleep behind a wall");
    }

    @Test
    void postStayAndStraysAnswerButFollowersAndBusyGuardsDoNot() {
        for (GuardRole role : new GuardRole[] {GuardRole.HOME, GuardRole.AREA, GuardRole.POST, GuardRole.PATROL, GuardRole.STAY, GuardRole.UNASSIGNED}) {
            assertTrue(HornRules.mayAnswer(role, false, false, false, false, false, true), role.name());
        }
        assertFalse(HornRules.mayAnswer(GuardRole.POST, true, false, false, false, false, true), "following");
        assertFalse(HornRules.mayAnswer(GuardRole.STAY, false, true, false, false, false, true), "holding for a leader");
        assertFalse(HornRules.mayAnswer(GuardRole.POST, false, false, true, false, false, true), "fighting");
        assertFalse(HornRules.mayAnswer(GuardRole.POST, false, false, false, true, false, true), "answering already");
        assertFalse(HornRules.mayAnswer(GuardRole.POST, false, false, false, false, true, true), "retreating");
        assertFalse(HornRules.mayAnswer(GuardRole.POST, false, false, false, false, false, false), "not related");
        assertFalse(HornRules.mayAnswer(GuardRole.CAMP_ROUTE, false, false, false, false, false, true), "camp route");
    }

    @Test
    void relatedMeansSameSettlementOrStrayOrSameOwner() {
        assertTrue(HornRules.related(true, true, false, false));
        assertFalse(HornRules.related(false, true, true, false), "another settlement");
        assertTrue(HornRules.related(false, true, false, true), "a stray comes");
        assertTrue(HornRules.related(false, false, true, false), "no settlement: same owner");
        assertFalse(HornRules.related(false, false, false, false));
    }
}
