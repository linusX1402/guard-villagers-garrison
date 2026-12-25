package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GuardSpeedTest {
    private static final double BASE = 0.5;
    private static final double TOP = 0.35;

    private static double speed(double modifier, boolean catchingUp) {
        return BASE * GuardSpeed.limit(modifier, BASE, TOP, catchingUp);
    }

    @Test
    void noGoalIsFasterThanTheTopSpeed() {
        for (double modifier : new double[] {0.7, 0.75, 0.8, 1.0, 1.2}) assertEquals(TOP, speed(modifier, false), 1e-9);
    }

    @Test
    void slowerGoalsKeepTheirSpeed() {
        assertEquals(0.3, speed(0.6, false), 1e-9);
        assertEquals(0.15, speed(0.3, false), 1e-9);
    }

    @Test
    void strollsAreSlowerThanTheChase() {
        assertEquals(0.21, speed(0.5, false), 1e-9);
    }

    @Test
    void aFollowerThatFellBehindIsALittleFaster() {
        assertEquals(0.4, speed(0.8, true), 0.003);
        assertEquals(TOP, speed(0.8, false), 1e-9);
    }

    @Test
    void limitingTwiceChangesNothing() {
        for (double modifier : new double[] {0.5, 0.7, 1.0}) {
            double once = GuardSpeed.limit(modifier, BASE, TOP, false);
            assertEquals(once, GuardSpeed.limit(once, BASE, TOP, false), 1e-9);
        }
    }

    @Test
    void aGuardWithoutBaseSpeedIsLeftAlone() {
        assertEquals(0.7, GuardSpeed.limit(0.7, 0, TOP, false), 1e-9);
    }
}
