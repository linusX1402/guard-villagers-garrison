package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.land.SettlementLevel;
import org.junit.jupiter.api.Test;

class SettlementCapsTest {
    private static final SettlementLevels.LevelTable DEFAULTS = new SettlementLevels.LevelTable(
            new SettlementLevels.LevelSpec(16, 8, 0), new SettlementLevels.LevelSpec(36, 16, 150),
            new SettlementLevels.LevelSpec(64, 32, 200), new SettlementLevels.LevelSpec(100, 48, 250),
            new SettlementLevels.LevelSpec(144, 64, 300));

    @Test void capForFollowsTheLevelTable() {
        assertEquals(8, SettlementCaps.capFor(SettlementLevel.OUTPOST, DEFAULTS));
        assertEquals(16, SettlementCaps.capFor(SettlementLevel.HAMLET, DEFAULTS));
        assertEquals(32, SettlementCaps.capFor(SettlementLevel.VILLAGE, DEFAULTS));
        assertEquals(48, SettlementCaps.capFor(SettlementLevel.TOWN, DEFAULTS));
        assertEquals(64, SettlementCaps.capFor(SettlementLevel.CASTLE, DEFAULTS));
    }

    @Test void aNegativeConfiguredCapClampsToZero() {
        SettlementLevels.LevelTable negative = new SettlementLevels.LevelTable(
                new SettlementLevels.LevelSpec(16, -5, 0), DEFAULTS.hamlet(), DEFAULTS.village(), DEFAULTS.town(), DEFAULTS.castle());
        assertEquals(0, SettlementCaps.capFor(SettlementLevel.OUTPOST, negative));
    }

    @Test void roomBelowTheCapOnly() {
        assertTrue(SettlementCaps.hasRoom(0, 1));
        assertTrue(SettlementCaps.hasRoom(31, 32));
        assertFalse(SettlementCaps.hasRoom(32, 32), "at the cap is full");
        assertFalse(SettlementCaps.hasRoom(40, 32));
        assertFalse(SettlementCaps.hasRoom(0, 0), "cap 0 lets nobody join");
    }

    @Test void overOnlyAboveTheCap() {
        assertFalse(SettlementCaps.over(32, 32), "at the cap is not over");
        assertTrue(SettlementCaps.over(33, 32));
        assertFalse(SettlementCaps.over(0, 0));
        assertTrue(SettlementCaps.over(1, 0));
        assertFalse(SettlementCaps.over(5, 32));
    }
}
