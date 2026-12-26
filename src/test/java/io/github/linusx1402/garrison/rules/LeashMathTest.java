package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LeashMathTest {
    @Test void beyondLeash() {
        assertFalse(LeashMath.beyondLeash(0, 24));
        assertFalse(LeashMath.beyondLeash(24, 24));
        assertTrue(LeashMath.beyondLeash(24.01, 24));
    }

    @Test void targetWithinLimitPlusReach() {
        assertTrue(LeashMath.mayTarget(26, 24, 3, 20));
        assertTrue(LeashMath.mayTarget(27, 24, 3, 20));
        assertFalse(LeashMath.mayTarget(27.1, 24, 3, 20));
    }

    @Test void closeEnemiesAreFoughtABitBeyondTheLimit() {
        assertTrue(LeashMath.mayTarget(19, 8, 3, 8));
        assertFalse(LeashMath.mayTarget(19, 8, 3, 8.1));
        assertFalse(LeashMath.mayTarget(19.1, 8, 3, 8));
    }

    @Test void alwaysDefendsItself() {
        assertTrue(LeashMath.mayTarget(100, 8, 3, 3));
        assertFalse(LeashMath.mayTarget(100, 8, 3, 3.1));
    }
}
