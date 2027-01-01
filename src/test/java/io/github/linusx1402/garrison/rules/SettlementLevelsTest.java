package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelSpec;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import org.junit.jupiter.api.Test;

class SettlementLevelsTest {
    private static final LevelTable DEFAULTS = new LevelTable(
            new LevelSpec(16, 8, 0), new LevelSpec(36, 16, 150), new LevelSpec(64, 32, 200),
            new LevelSpec(100, 48, 250), new LevelSpec(144, 64, 300));

    @Test void chunkBoundaries() {
        assertEquals(SettlementLevel.OUTPOST, SettlementLevels.fitting(1, 0, DEFAULTS));
        assertEquals(SettlementLevel.OUTPOST, SettlementLevels.fitting(16, 0, DEFAULTS));
        assertEquals(SettlementLevel.HAMLET, SettlementLevels.fitting(17, 0, DEFAULTS));
        assertEquals(SettlementLevel.HAMLET, SettlementLevels.fitting(36, 0, DEFAULTS));
        assertEquals(SettlementLevel.VILLAGE, SettlementLevels.fitting(37, 0, DEFAULTS));
        assertEquals(SettlementLevel.CASTLE, SettlementLevels.fitting(144, 0, DEFAULTS));
    }

    @Test void moreThanCastleStaysCastle() {
        assertEquals(SettlementLevel.CASTLE, SettlementLevels.fitting(145, 0, DEFAULTS));
        assertEquals(SettlementLevel.CASTLE, SettlementLevels.fitting(10, 65, DEFAULTS));
    }

    @Test void membersRaiseTheLevel() {
        assertEquals(SettlementLevel.OUTPOST, SettlementLevels.fitting(10, 8, DEFAULTS));
        assertEquals(SettlementLevel.HAMLET, SettlementLevels.fitting(10, 9, DEFAULTS));
        assertEquals(SettlementLevel.VILLAGE, SettlementLevels.fitting(10, 17, DEFAULTS));
        assertEquals(SettlementLevel.TOWN, SettlementLevels.fitting(10, 33, DEFAULTS));
    }

    @Test void customTableAndNonMonotonicLimits() {
        LevelTable odd = new LevelTable(new LevelSpec(4, 2, 0), new LevelSpec(2, 1, 10), new LevelSpec(50, 50, 20),
                new LevelSpec(60, 60, 30), new LevelSpec(70, 70, 40));
        assertEquals(SettlementLevel.OUTPOST, SettlementLevels.fitting(3, 2, odd));
        assertEquals(SettlementLevel.VILLAGE, SettlementLevels.fitting(5, 2, odd), "hamlet is smaller than outpost, so it is skipped");
        assertEquals(SettlementLevel.OUTPOST, SettlementLevels.fitting(2, 1, odd), "lowest in ordinal order wins");
    }

    @Test void specReadsTheTable() {
        assertEquals(new LevelSpec(100, 48, 250), SettlementLevels.spec(SettlementLevel.TOWN, DEFAULTS));
    }
}
