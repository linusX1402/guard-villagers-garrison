package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.ReplenishRules.NONE;
import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.ReplenishRules.Action;
import io.github.linusx1402.garrison.rules.ReplenishRules.Decision;
import org.junit.jupiter.api.Test;

class ReplenishRulesTest {
    private static final long DAY = ReplenishRules.DAY_TICKS;

    @Test
    void firstSightWaitsAFullInterval() {
        Decision d = ReplenishRules.decide(3, 2, false, NONE, 1000, DAY);
        assertEquals(Action.WAIT, d.action());
        assertEquals(1000 + DAY, d.nextDue());
        assertFalse(d.seen());
        // still waiting before it is over, even though a guard is missing
        assertEquals(Action.WAIT, ReplenishRules.decide(3, 0, false, 1000 + DAY, 1000 + DAY - 1, DAY).action());
    }

    @Test
    void afterTheFirstIntervalTheNormalRulesApply() {
        Decision d = ReplenishRules.decide(3, 0, false, 5000, 5000, DAY);
        assertEquals(Action.SPAWN, d.action());
        assertTrue(d.seen());
        Decision full = ReplenishRules.decide(3, 3, false, 5000, 5000, DAY);
        assertEquals(Action.WAIT, full.action());
        assertTrue(full.seen());
        assertEquals(NONE, full.nextDue());
    }

    @Test
    void aLoweredConfigShortensARunningTimer() {
        assertEquals(100 + 2 * DAY, ReplenishRules.clamped(100 + 30 * DAY, 100, 1, 2));
        assertEquals(500, ReplenishRules.clamped(500, 100, 1, 2));
        assertEquals(NONE, ReplenishRules.clamped(NONE, 100, 1, 2));
    }

    @Test
    void dueSpawnsOneAndNotDueWaits() {
        assertEquals(Action.SPAWN, ReplenishRules.decide(3, 2, true, 500, 500, DAY).action());
        assertEquals(Action.SPAWN, ReplenishRules.decide(3, 0, true, 500, 900, DAY).action());
        Decision early = ReplenishRules.decide(3, 2, true, 500, 499, DAY);
        assertEquals(Action.WAIT, early.action());
        assertEquals(500, early.nextDue());
    }

    @Test
    void noStacking() {
        // a spawn at 500 with two still missing starts the next interval, it does not spawn again at once
        assertEquals(500 + DAY, ReplenishRules.afterSpawn(true, 3, 500, 500, DAY));
        assertEquals(Action.WAIT, ReplenishRules.decide(3, 1, true, 500 + DAY, 501, DAY).action());
        // the last missing one clears the timer
        assertEquals(NONE, ReplenishRules.afterSpawn(true, 1, 500, 500, DAY));
        // no success: stays due and tries again next scan
        assertEquals(500, ReplenishRules.afterSpawn(false, 2, 500, 900, DAY));
    }

    @Test
    void noneWhenFull() {
        Decision d = ReplenishRules.decide(3, 3, true, 500, 900, DAY);
        assertEquals(Action.WAIT, d.action());
        assertEquals(NONE, d.nextDue());
        assertEquals(NONE, ReplenishRules.decide(3, 4, true, NONE, 900, DAY).nextDue());
    }

    @Test
    void timerStartsWhenOneGoesMissing() {
        Decision d = ReplenishRules.decide(3, 2, true, NONE, 7000, DAY);
        assertEquals(Action.WAIT, d.action());
        assertEquals(7000 + DAY, d.nextDue());
    }

    @Test
    void zeroIsOff() {
        assertTrue(ReplenishRules.off(0, 2));
        assertTrue(ReplenishRules.off(1, 0));
        assertFalse(ReplenishRules.off(1, 2));
        assertEquals(NONE, ReplenishRules.interval(0, 2, 0.5));
        assertEquals(Action.WAIT, ReplenishRules.decide(3, 0, true, 0, 900, NONE).action());
    }

    @Test
    void minAboveMaxSwaps() {
        assertEquals(DAY, ReplenishRules.interval(2, 1, 0.0));
        assertEquals(2 * DAY, ReplenishRules.interval(2, 1, 0.9999999999));
        long mid = ReplenishRules.interval(1, 2, 0.5);
        assertTrue(mid > DAY && mid < 2 * DAY);
        assertEquals(DAY, ReplenishRules.interval(1, 1, 0.7));
    }
}
