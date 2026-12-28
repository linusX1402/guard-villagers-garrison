package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HelpRulesTest {
    @Test
    void helperCounts() {
        int[] enemies = {0, 1, 2, 5, 10};
        int[] cap6 = {0, 2, 3, 6, 6};
        int[] cap3 = {0, 2, 3, 3, 3};
        for (int i = 0; i < enemies.length; i++) {
            assertEquals(cap6[i], HelpRules.helpersWanted(enemies[i], 6), "cap 6, enemies " + enemies[i]);
            assertEquals(cap3[i], HelpRules.helpersWanted(enemies[i], 3), "cap 3, enemies " + enemies[i]);
        }
        assertEquals(0, HelpRules.helpersWanted(-1, 6));
    }

    @Test
    void onlyHomeAndAreaMayAnswer() {
        for (GuardRole role : GuardRole.values()) {
            boolean expected = role == GuardRole.HOME || role == GuardRole.AREA;
            assertEquals(expected, HelpRules.mayAnswer(role, false, false, false, false, false, true), role.name());
        }
    }

    @Test
    void eachFlagBlocks() {
        assertTrue(HelpRules.mayAnswer(GuardRole.HOME, false, false, false, false, false, true));
        assertFalse(HelpRules.mayAnswer(GuardRole.HOME, true, false, false, false, false, true), "following");
        assertFalse(HelpRules.mayAnswer(GuardRole.HOME, false, true, false, false, false, true), "holding");
        assertFalse(HelpRules.mayAnswer(GuardRole.HOME, false, false, true, false, false, true), "has target");
        assertFalse(HelpRules.mayAnswer(GuardRole.AREA, false, false, false, true, false, true), "away");
        assertFalse(HelpRules.mayAnswer(GuardRole.AREA, false, false, false, false, true, true), "returning");
        assertFalse(HelpRules.mayAnswer(GuardRole.AREA, false, false, false, false, false, false), "other settlement");
    }

    @Test
    void cooldownBoundary() {
        assertFalse(HelpRules.cooldownPassed(99, 100));
        assertTrue(HelpRules.cooldownPassed(100, 100));
        assertTrue(HelpRules.cooldownPassed(101, 100));
    }

    @Test
    void rangeBoundary() {
        assertTrue(HelpRules.withinRange(48.0, 48));
        assertFalse(HelpRules.withinRange(48.01, 48));
        assertTrue(HelpRules.withinRange(0, 48));
    }
}
