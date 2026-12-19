package io.github.linusx1402.garrison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GarrisonConfigTest {
    @Test
    void defaultsMatchDesign() {
        assertEquals(100.0, GarrisonConfig.REPUTATION_THRESHOLD.getDefault());
        assertEquals(32, GarrisonConfig.HOME_RADIUS.getDefault());
        assertEquals(96, GarrisonConfig.SETTLEMENT_RADIUS.getDefault());
        assertEquals(160, GarrisonConfig.MAX_RETURN_DISTANCE.getDefault());
        assertEquals(8, GarrisonConfig.CHASE_POST.getDefault());
    }

    @Test
    void defaultsAreWithinTheirOwnRanges() {
        assertTrue(GarrisonConfig.DECAY_FLOOR.getDefault() > 0 && GarrisonConfig.DECAY_FLOOR.getDefault() < 1);
        assertTrue(GarrisonConfig.REPUTATION_MIN.getDefault() < 0);
        assertTrue(GarrisonConfig.REPUTATION_MAX.getDefault() > GarrisonConfig.REPUTATION_THRESHOLD.getDefault());
    }
}
