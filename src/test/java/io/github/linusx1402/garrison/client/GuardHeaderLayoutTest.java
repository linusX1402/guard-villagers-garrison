package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GuardHeaderLayoutTest {
    @Test
    void blockHeightOnlyDependsOnTheWindow() {
        assertEquals(70, GuardHeaderLayout.blockHeight(360));
        assertEquals(70, GuardHeaderLayout.blockHeight(300));
        assertEquals(48, GuardHeaderLayout.blockHeight(299));
    }

    @Test
    void narrowColumnsDropThePreview() {
        assertTrue(GuardHeaderLayout.showsPreview(true, 150));
        assertFalse(GuardHeaderLayout.showsPreview(true, 149));
        assertFalse(GuardHeaderLayout.showsPreview(false, 300));
    }

    @Test
    void previewRunsFromTheHeartsToTheRightEdge() {
        // The 420 window has 398 content px and a 62% detail column.
        int column = 398 - 398 * 38 / 100 - 6;
        assertEquals(column - 81 - 6, GuardHeaderLayout.previewWidth(column));
        assertTrue(GuardHeaderLayout.previewWidth(column) > 60);
    }

    @Test
    void kindLineLeavesRoomForTheHearts() {
        assertTrue(GuardHeaderLayout.KIND_LINE >= 12 + io.github.linusx1402.garrison.client.screen.widget.HeartRow.height(20, 20, 20, 10));
        assertTrue(GuardHeaderLayout.KIND_LINE + 9 <= GuardHeaderLayout.BLOCK_H_LOW);
    }

    @Test
    void upToTwoRowsOfHeartsChangeNothing() {
        int pitch = 10;
        for (int rows : new int[] {0, 1, 2}) {
            assertEquals(0, GuardHeaderLayout.extraHeight(rows, pitch));
            assertEquals(GuardHeaderLayout.KIND_LINE, GuardHeaderLayout.kindLine(rows, pitch));
            assertEquals(70, GuardHeaderLayout.blockHeight(360, rows, pitch));
        }
    }

    @Test
    void everyRowBeyondTwoPushesTheRestDown() {
        int pitch = 10;
        assertEquals(10, GuardHeaderLayout.extraHeight(3, pitch));
        assertEquals(20, GuardHeaderLayout.extraHeight(4, pitch));
        assertEquals(80, GuardHeaderLayout.extraHeight(10, pitch));
        assertEquals(GuardHeaderLayout.KIND_LINE + 10, GuardHeaderLayout.kindLine(3, pitch));
        assertEquals(70 + 20, GuardHeaderLayout.blockHeight(360, 4, pitch));
        assertEquals(48 + 80, GuardHeaderLayout.blockHeight(299, 10, pitch));
    }

    @Test
    void theTypeLineStaysBelowTheLastRowOfHearts() {
        int pitch = io.github.linusx1402.garrison.client.screen.widget.HeartRow.ROW_PITCH;
        for (int rows = 1; rows <= 10; rows++) {
            int lastRowEnd = 12 + (rows - 1) * pitch + io.github.linusx1402.garrison.client.screen.widget.HeartRow.HEART;
            assertTrue(GuardHeaderLayout.kindLine(rows, pitch) >= lastRowEnd, "rows " + rows);
        }
    }
}
