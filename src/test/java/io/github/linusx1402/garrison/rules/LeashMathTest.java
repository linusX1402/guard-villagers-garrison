package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LeashMathTest {
    @Test void ridingAwayBetweenChargesIsNoChase() {
        // The enemy is within a post's chase limit (8) plus reach (3): the rider may get 16 blocks further.
        assertEquals(27, LeashMath.leash(8, true, 11, 3));
        assertEquals(8, LeashMath.leash(8, true, 11.01, 3));
        assertEquals(8, LeashMath.leash(8, false, 0, 3));
    }

    @Test void beyondLeash() {
        assertFalse(LeashMath.beyondLeash(0, 24));
        assertFalse(LeashMath.beyondLeash(24, 24));
        assertTrue(LeashMath.beyondLeash(24.01, 24));
    }

    @Test void targetWithinLimitPlusReach() {
        assertTrue(LeashMath.mayTarget(26, 24, 3, false, 10));
        assertTrue(LeashMath.mayTarget(27, 24, 3, false, 10));
        assertFalse(LeashMath.mayTarget(27.1, 24, 3, false, 1));
    }

    @Test void returningOnlyInsideZoneOrClose() {
        assertTrue(LeashMath.mayTarget(0, 24, 3, true, 20));
        assertTrue(LeashMath.mayTarget(10, 24, 3, true, 3));
        assertFalse(LeashMath.mayTarget(10, 24, 3, true, 3.1));
    }
}
