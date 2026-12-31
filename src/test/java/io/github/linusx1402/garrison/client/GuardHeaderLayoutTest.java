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
}
