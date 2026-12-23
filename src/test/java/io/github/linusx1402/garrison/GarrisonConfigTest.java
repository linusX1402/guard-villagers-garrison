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
    void villageBuildingDefaultsMatchDesign() {
        // 30 / 55 / 13 / 2 percent of villages get 0 / 1 / 2 / 3 garrison buildings
        assertEquals(30, GarrisonConfig.COUNT_0.getDefault());
        assertEquals(55, GarrisonConfig.COUNT_1.getDefault());
        assertEquals(13, GarrisonConfig.COUNT_2.getDefault());
        assertEquals(2, GarrisonConfig.COUNT_3.getDefault());
        assertEquals(100, GarrisonConfig.COUNT_0.getDefault() + GarrisonConfig.COUNT_1.getDefault()
                + GarrisonConfig.COUNT_2.getDefault() + GarrisonConfig.COUNT_3.getDefault());
        assertTrue(GarrisonConfig.GARRISON_STREET_WEIGHT.getDefault() > 0);
        assertEquals(0.3, GarrisonConfig.GARRISON_STREET_PROMOTE.getDefault());
        assertEquals(2, GarrisonConfig.WEIGHT_BARRACKS.getDefault());
        assertEquals(1, GarrisonConfig.WEIGHT_GUARD_TOWER.getDefault());
        assertEquals(1, GarrisonConfig.WEIGHT_ARMOURY.getDefault());
    }

    @Test
    void defaultsAreWithinTheirOwnRanges() {
        assertTrue(GarrisonConfig.DECAY_FLOOR.getDefault() > 0 && GarrisonConfig.DECAY_FLOOR.getDefault() < 1);
        assertTrue(GarrisonConfig.REPUTATION_MIN.getDefault() < 0);
        assertTrue(GarrisonConfig.REPUTATION_MAX.getDefault() > GarrisonConfig.REPUTATION_THRESHOLD.getDefault());
    }
}
