package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MountedSpeedRulesTest {
    @Test
    void ridesFurtherFromAFasterEnemy() {
        double zombie = MountedSpeedRules.rideAway(2, 13, 8.6, 2.3);
        double vindicator = MountedSpeedRules.rideAway(2, 13, 8.6, 5.3);
        assertEquals(15, zombie, 0.1);
        assertEquals(28, vindicator, 0.5);
        // It cannot get away at all: as far as it goes.
        assertEquals(28, MountedSpeedRules.rideAway(2, 13, 4.3, 5.3));
        assertEquals(8, MountedSpeedRules.rideAway(12, 13, 8.6, 0));
    }

    @Test
    void attributeBecomesSqrtOfFactorTimesRaw() {
        for (double raw : new double[] {0.1125, 0.225, 0.3375}) {
            double amount = MountedSpeedRules.amount(1.0, raw).orElseThrow();
            assertEquals(Math.sqrt(raw), raw * (1 + amount), 1e-12);
            // a mob at modifier 1.0 then moves as fast as a player rides: 43.2 * raw
            assertEquals(43.2 * raw, MountedSpeedRules.groundSpeed(raw * (1 + amount), 1.0), 1e-9);
        }
    }

    @Test
    void factorScalesTheSpeedLinearly() {
        double raw = 0.225;
        double amount = MountedSpeedRules.amount(1.5, raw).orElseThrow();
        assertEquals(1.5 * 43.2 * raw, MountedSpeedRules.groundSpeed(raw * (1 + amount), 1.0), 1e-9);
    }

    @Test
    void rawUndoesTheKnownModifiers() {
        double raw = 0.2;
        double amount = MountedSpeedRules.amount(1.0, raw).orElseThrow();
        double current = raw * 2.5 * (1 + amount);
        assertEquals(raw, MountedSpeedRules.raw(current, 1.5, amount), 1e-12);
        assertEquals(raw, MountedSpeedRules.raw(raw), 1e-12);
    }

    @Test
    void stunnedOrZeroRawGivesNoAmount() {
        assertTrue(MountedSpeedRules.amount(1.0, 0.0).isEmpty());
        assertTrue(MountedSpeedRules.amount(1.0, -0.1).isEmpty());
        assertTrue(MountedSpeedRules.amount(0.0, 0.2).isEmpty());
    }

    @Test
    void dutySpeedsAreAQuarterAndAThird() {
        double v = Math.sqrt(0.225);
        double full = MountedSpeedRules.groundSpeed(v, 1.0);
        assertEquals(0.25, MountedSpeedRules.groundSpeed(v, 0.5) / full, 1e-9);
        assertEquals(0.36, MountedSpeedRules.groundSpeed(v, 0.6) / full, 1e-9);
    }

    @Test
    void approachGrowsWithSpeedAndDelay() {
        assertEquals(10.0, MountedSpeedRules.approachDistance(10, 5.0, 12), 1e-9);
        assertEquals(2.25 + 14.6 * 15 / 20.0 + 1.0, MountedSpeedRules.approachDistance(10, 14.6, 15), 1e-9);
    }
}
