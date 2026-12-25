package io.github.linusx1402.garrison.client.highlight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FollowMarkersTest {
    @Test
    void fullUpToFadeStartAndGoneAtLimit() {
        assertEquals(1.0F, FollowMarkers.alpha(0));
        assertEquals(1.0F, FollowMarkers.alpha(FollowMarkers.FADE_START * FollowMarkers.FADE_START));
        assertEquals(0.0F, FollowMarkers.alpha(FollowMarkers.LIMIT * FollowMarkers.LIMIT));
        assertEquals(0.0F, FollowMarkers.alpha(1e6));
    }

    @Test
    void fadesInBetween() {
        double mid = (FollowMarkers.FADE_START + FollowMarkers.LIMIT) / 2;
        assertEquals(0.5F, FollowMarkers.alpha(mid * mid), 1e-4F);
        assertTrue(FollowMarkers.alpha(28 * 28) < FollowMarkers.alpha(26 * 26));
    }

    @Test
    void iconBottomClearsTheNameTag() {
        // The name tag text reaches about 0.23 blocks above its attachment point.
        assertTrue(FollowMarkers.GAP >= 0.25F);
    }
}
