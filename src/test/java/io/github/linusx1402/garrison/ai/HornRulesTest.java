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
    void blowsOnlyWhenFarFreeAndNotHurt() {
        assertTrue(HornRules.mayBlow(true, 20, false, false, false, false, true));
        assertFalse(HornRules.mayBlow(false, 20, false, false, false, false, true));
        assertFalse(HornRules.mayBlow(true, 6, false, false, false, false, true), "target within 6 blocks");
        assertFalse(HornRules.mayBlow(true, 20, true, false, false, false, true), "already has a target");
        assertFalse(HornRules.mayBlow(true, 20, false, true, false, false, true), "hurt a moment ago");
        assertFalse(HornRules.mayBlow(true, 20, false, false, true, false, true), "retreating or evading");
        assertFalse(HornRules.mayBlow(true, 20, false, false, false, true, true), "back seat of a camel");
        assertFalse(HornRules.mayBlow(true, 20, false, false, false, false, false), "cooldown");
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
