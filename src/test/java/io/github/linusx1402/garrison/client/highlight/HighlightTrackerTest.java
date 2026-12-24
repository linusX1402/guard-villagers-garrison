package io.github.linusx1402.garrison.client.highlight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HighlightTrackerTest {
    @Test
    void timedGlowEndsAfterItsTicks() {
        HighlightTracker t = new HighlightTracker();
        t.highlight(7, 100, 200);
        assertTrue(t.isGlowing(7, 100));
        assertTrue(t.isGlowing(7, 299));
        assertFalse(t.isGlowing(7, 300));
    }

    @Test
    void repeatedCallRestartsTheTime() {
        HighlightTracker t = new HighlightTracker();
        t.highlight(7, 0, 200);
        t.highlight(7, 150, 200);
        assertTrue(t.isGlowing(7, 349));
        assertFalse(t.isGlowing(7, 350));
    }

    @Test
    void heldGlowsUntilReleased() {
        HighlightTracker t = new HighlightTracker();
        t.hold(3);
        assertTrue(t.isGlowing(3, 1_000_000));
        t.release(3);
        assertFalse(t.isGlowing(3, 1_000_000));
    }

    @Test
    void releaseKeepsARunningTimedGlow() {
        HighlightTracker t = new HighlightTracker();
        t.highlight(3, 0, 100);
        t.hold(3);
        t.release(3);
        assertTrue(t.isGlowing(3, 50));
        assertFalse(t.isGlowing(3, 100));
    }

    @Test
    void unknownIdsAreHarmless() {
        HighlightTracker t = new HighlightTracker();
        t.release(99);
        assertFalse(t.isGlowing(99, 0));
        t.prune(0);
        assertTrue(t.isEmpty());
    }

    @Test
    void pruneDropsOnlyExpiredAndClearDropsAll() {
        HighlightTracker t = new HighlightTracker();
        t.highlight(1, 0, 10);
        t.highlight(2, 0, 100);
        t.hold(3);
        t.prune(50);
        assertFalse(t.isGlowing(1, 5));
        assertTrue(t.isGlowing(2, 50));
        assertTrue(t.isGlowing(3, 50));
        t.clear();
        assertTrue(t.isEmpty());
        assertEquals(false, t.isGlowing(2, 50));
    }
}
