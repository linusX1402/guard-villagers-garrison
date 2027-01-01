package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.RetreatRecoverRules.Move;
import org.junit.jupiter.api.Test;

class RetreatRecoverRulesTest {
    @Test
    void closeWithShieldBacksOffFacing() {
        assertEquals(Move.BACK_OFF_FACING, RetreatRecoverRules.move(true, false, 3, false));
        assertEquals(Move.BACK_OFF_FACING, RetreatRecoverRules.move(true, false, 6, false));
    }

    @Test
    void farTurnsAndRuns() {
        assertEquals(Move.RUN, RetreatRecoverRules.move(true, false, 6.5, false));
    }

    @Test
    void keepsBackingUpToTheHysteresis() {
        assertEquals(Move.BACK_OFF_FACING, RetreatRecoverRules.move(true, false, 6.5, true));
        assertEquals(Move.RUN, RetreatRecoverRules.move(true, false, 7.5, true));
    }

    @Test
    void noShieldCooldownOrMountAlwaysRuns() {
        assertEquals(Move.RUN, RetreatRecoverRules.move(false, false, 2, false));
        assertEquals(Move.RUN, RetreatRecoverRules.move(true, true, 2, true));
    }

    @Test
    void drinksOnlyWhenRestingBelowReturnWithPotionAndNoEffect() {
        assertTrue(RetreatRecoverRules.shouldDrink(true, true, true, true, false, false));
        assertFalse(RetreatRecoverRules.shouldDrink(false, true, true, true, false, false));
        assertFalse(RetreatRecoverRules.shouldDrink(true, false, true, true, false, false));
        assertFalse(RetreatRecoverRules.shouldDrink(true, true, false, true, false, false));
        assertFalse(RetreatRecoverRules.shouldDrink(true, true, true, false, false, false));
        assertFalse(RetreatRecoverRules.shouldDrink(true, true, true, true, true, false));
        assertFalse(RetreatRecoverRules.shouldDrink(true, true, true, true, false, true));
    }

    @Test
    void stuckWhenBarelyMoved() {
        assertTrue(RetreatRecoverRules.stuck(0.05));
        assertTrue(RetreatRecoverRules.stuck(-1.0), "walking towards the threat is no way out");
        assertFalse(RetreatRecoverRules.stuck(1.0));
    }
}
