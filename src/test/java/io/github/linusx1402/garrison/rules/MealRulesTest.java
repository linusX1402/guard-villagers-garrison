package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MealRulesTest {
    @Test
    void plainFoodIsAlwaysFine() {
        assertTrue(MealRules.mayEat(false, false, true, true));
        assertTrue(MealRules.mayEat(false, false, false, false));
    }

    @Test
    void goldenAppleWaitsWhileBothEffectsWork() {
        assertTrue(MealRules.mayEat(true, true, false, false), "the first one");
        assertFalse(MealRules.mayEat(true, true, true, true));
        assertTrue(MealRules.mayEat(true, true, false, true), "regeneration ran out");
        assertTrue(MealRules.mayEat(true, true, true, false), "absorption used up");
    }

    @Test
    void foodWithOneEffectWaitsForThatEffect() {
        assertFalse(MealRules.mayEat(true, false, true, false));
        assertTrue(MealRules.mayEat(true, false, false, true));
        assertFalse(MealRules.mayEat(false, true, false, true));
        assertTrue(MealRules.mayEat(false, true, true, false));
    }
}
