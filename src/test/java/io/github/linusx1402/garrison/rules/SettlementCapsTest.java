package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class SettlementCapsTest {
    private static final Settlement VILLAGE = new Settlement(UUID.randomUUID(), SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
    private static final Settlement BOARD = new Settlement(UUID.randomUUID(), SettlementKind.BOARD, Level.NETHER, new BlockPos(500, 64, -500));

    @Test void capForReturnsTheConfiguredValueForEverySettlement() {
        assertEquals(32, SettlementCaps.capFor(VILLAGE, 32));
        assertEquals(32, SettlementCaps.capFor(BOARD, 32));
        assertEquals(0, SettlementCaps.capFor(VILLAGE, 0));
        assertEquals(1024, SettlementCaps.capFor(BOARD, 1024));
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
