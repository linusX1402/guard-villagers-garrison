package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpearJabTest {
    @Test
    void guardsLowerTheSpearInHalfTheTime() {
        assertEquals(6, SpearJab.setupTicks(12));
        assertEquals(8, SpearJab.setupTicks(15));
        assertEquals(0, SpearJab.shownTicks(0, 12));
        assertEquals(12, SpearJab.shownTicks(6, 12));
        assertEquals(26, SpearJab.shownTicks(20, 12));
    }

    @Test
    void noChargeAtAnEnemyThatArrivesFirst() {
        assertTrue(SpearJab.enoughTime(5.5, 1, 4, 0, 6));
        assertTrue(SpearJab.enoughTime(5.5, 1, 4, -5.3, 6));
        assertFalse(SpearJab.enoughTime(3, 1, 4, -5.3, 6));
    }

    // Vanilla spears: damage threshold 4.6 blocks per second of relative speed, 0 attacker speed (wood to netherite).
    private static final double MIN_RELATIVE = 4.6;

    @Test
    void normalGuardOnFlatGroundAlwaysCharges() {
        // Base mod guard: speed 0.5, charge modifier 0.7, default cap 0.35; target standing, approaching or walking away.
        double speed = SpearJab.chargeSpeed(0.5, 0.5, 0.7, 0.35, false);
        for (double away : new double[] {-4.6, 0, 2.3, 4.0}) {
            assertTrue(SpearJab.reachesThreshold(speed, away, 0, MIN_RELATIVE), "away " + away);
            assertFalse(SpearJab.jabInstead(8, 1.0, false, false, true));
        }
    }

    @Test
    void capEqualToTheChargeLeavesItUntouched() {
        assertEquals(0.35 * 0.35 * 44, SpearJab.chargeSpeed(0.5, 0.5, 0.7, 0.35, false), 1e-9);
    }

    @Test
    void slowGroundStillCharges() {
        double speed = SpearJab.chargeSpeed(0.5, 0.5, 0.7, 0.35, true);
        assertTrue(SpearJab.reachesThreshold(speed, 0, 0, MIN_RELATIVE));
    }

    @Test
    void heavyEffectsAndFastFleeingTargetJab() {
        double crawling = SpearJab.chargeSpeed(0.05, 0.5, 0.7, 0.35, true);
        assertFalse(SpearJab.reachesThreshold(crawling, 0, 0, MIN_RELATIVE));
        double speed = SpearJab.chargeSpeed(0.5, 0.5, 0.7, 0.35, false);
        assertFalse(SpearJab.reachesThreshold(speed, speed, 0, MIN_RELATIVE));
    }

    @Test
    void attackerSpeedThresholdCounts() {
        assertFalse(SpearJab.reachesThreshold(3.0, 0, 20.0, 0));
        assertTrue(SpearJab.reachesThreshold(5.0, 0, 20.0, 0));
        assertTrue(SpearJab.reachesThreshold(0, 0, 0, 0));
    }

    @Test
    void jabsWhenCloseBlockingOrTooSlow() {
        assertTrue(SpearJab.jabInstead(0.8, 1.0, false, false, true));
        assertTrue(SpearJab.jabInstead(2.5, 1.0, true, false, true));
        assertTrue(SpearJab.jabInstead(6, 1.0, false, true, true));
        assertTrue(SpearJab.jabInstead(6, 1.0, false, false, false));
        assertFalse(SpearJab.jabInstead(6, 1.0, false, false, true));
    }

    @Test
    void lowerCapSlowsTheChargeConsistently() {
        assertEquals(0.25 * 0.25 * 44, SpearJab.chargeSpeed(0.5, 0.5, 0.7, 0.25, false), 1e-9);
    }
}
