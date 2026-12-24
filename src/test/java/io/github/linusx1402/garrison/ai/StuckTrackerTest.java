package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Config values are passed in: GarrisonConfig cannot be read in plain unit tests. */
class StuckTrackerTest {
    private static final int AFTER = 5;
    private static final int RETRY = 2400;

    @Test
    void stuckAfterTheConfiguredFailures() {
        StuckTracker t = new StuckTracker();
        for (int i = 1; i < AFTER; i++) {
            assertFalse(t.failed(i * 100, AFTER, RETRY), "failure " + i);
            assertFalse(t.stuck());
            assertFalse(t.holds(i * 100));
        }
        assertTrue(t.failed(1000, AFTER, RETRY));
        assertTrue(t.stuck());
        assertTrue(t.holds(1000));
        assertTrue(t.holds(1000 + RETRY - 1), "holds until the retry is due");
        assertEquals(1000 + RETRY, t.retryAt());
    }

    @Test
    void retryOnceThenHoldAgainOrRecover() {
        StuckTracker t = stuck(0);
        assertFalse(t.holds(RETRY), "the retry is due");
        assertTrue(t.retrying());
        assertFalse(t.holds(RETRY + 5), "the retry lasts until it fails or succeeds");
        // The retry fails: one failure is enough, the guard holds again for a full interval.
        assertTrue(t.failed(RETRY + 40, AFTER, RETRY));
        assertTrue(t.holds(RETRY + 41));
        assertEquals(RETRY + 40 + RETRY, t.retryAt());
        // The next retry succeeds.
        assertFalse(t.holds(2 * RETRY + 40));
        t.reached();
        assertFalse(t.stuck());
        assertEquals(0, t.failures());
        assertFalse(t.holds(1_000_000));
    }

    @Test
    void reachingInBetweenResetsTheCount() {
        StuckTracker t = new StuckTracker();
        for (int i = 0; i < AFTER - 1; i++) t.failed(i, AFTER, RETRY);
        t.reached();
        for (int i = 0; i < AFTER - 1; i++) assertFalse(t.failed(i, AFTER, RETRY));
        assertTrue(t.failed(9, AFTER, RETRY));
    }

    @Test
    void anOrderClearsIt() {
        StuckTracker t = stuck(0);
        t.clear();
        assertFalse(t.stuck());
        assertFalse(t.holds(1));
        assertEquals(0, t.failures());
    }

    @Test
    void aFailedRetryStaysStuckWhenTheLimitWasRaised() {
        StuckTracker t = new StuckTracker();
        t.restore(500); // loaded from a save
        assertTrue(t.stuck());
        assertTrue(t.holds(499));
        assertFalse(t.holds(500));
        assertTrue(t.failed(510, 100, RETRY), "a failed retry keeps the guard stuck");
        assertTrue(t.holds(511));
    }

    private static StuckTracker stuck(long at) {
        StuckTracker t = new StuckTracker();
        for (int i = 0; i < AFTER; i++) t.failed(at, AFTER, RETRY);
        assertTrue(t.stuck());
        return t;
    }
}
