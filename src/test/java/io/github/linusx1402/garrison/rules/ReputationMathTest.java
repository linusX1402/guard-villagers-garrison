package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.ReputationMath.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ReputationMathTest {
    static final double EPS = 1e-9;
    static final Curve TRADE = new Curve(0.95, 12);

    @Test void recovery() {
        assertEquals(8, recoveredCount(20, TICKS_PER_DAY, 12), EPS);
        assertEquals(14, recoveredCount(20, TICKS_PER_DAY / 2, 12), EPS);
        assertEquals(0, recoveredCount(5, 100 * TICKS_PER_DAY, 12), EPS, "long recovery bottoms out at 0");
    }

    @Test void timeGoingBackwardsIsNoRecovery() {
        assertEquals(20, recoveredCount(20, -5000, 12), EPS);
        Counter c = recover(new Counter(20, 10_000), 4_000, TRADE);
        assertEquals(20, c.count(), EPS);
        assertEquals(10_000, c.lastTick());
    }

    @Test void multiplierAndFloor() {
        assertEquals(1.0, multiplier(0, 0.95, 0.01), EPS);
        assertEquals(Math.pow(0.95, 10), multiplier(10, 0.95, 0.01), EPS);
        assertEquals(0.01, multiplier(1000, 0.95, 0.01), EPS);
        assertEquals(0.01, multiplier(1000, 0.25, 0.01), EPS);
    }

    @Test void rewardUsesRecoveredCountThenIncrements() {
        Curve help = new Curve(0.99, 20);
        Result r = reward(0, 2, new Counter(20, 0), TRADE, new Counter(0, 0), help, TICKS_PER_DAY, 0.01, -200, 1000);
        assertEquals(2 * Math.pow(0.95, 8), r.delta(), EPS);
        assertEquals(9, r.activity().count(), EPS);
        assertEquals(1, r.help().count(), EPS);
        assertEquals(TICKS_PER_DAY, r.activity().lastTick());
    }

    @Test void rewardMultipliesBothFactors() {
        Curve help = new Curve(0.5, 0);
        Result r = reward(0, 10, new Counter(1, 0), new Curve(0.5, 0), new Counter(2, 0), help, 0, 0.01, -200, 1000);
        assertEquals(10 * 0.5 * 0.25, r.delta(), EPS);
    }

    @Test void clampsReward() {
        Result r = reward(995, 60, Counter.EMPTY, TRADE, Counter.EMPTY, TRADE, 0, 0.01, -200, 1000);
        assertEquals(1000, r.reputation(), EPS);
        assertEquals(5, r.delta(), EPS);
    }

    @Test void penaltiesSkipMultipliersAndClamp() {
        assertEquals(75, penalise(100, 25, -200, 1000), EPS);
        assertEquals(-200, penalise(-190, 25, -200, 1000), EPS);
        assertEquals(1000, penalise(2000, 5, -200, 1000), EPS, "an out-of-range value is pulled back into range");
    }
}
