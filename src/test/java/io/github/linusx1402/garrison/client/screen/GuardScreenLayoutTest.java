package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.menu.GuardMenu;
import org.junit.jupiter.api.Test;

class GuardScreenLayoutTest {
    @Test
    void contentEndsOnTheInventoryLineWithoutStatus() {
        int line = GuardScreenLayout.bottomLine(10, 200);
        assertEquals(202, line);
        assertEquals(line, GuardScreenLayout.contentBottom(line, false, 0));
    }

    @Test
    void statusAndRideButtonTakeRoom() {
        int line = 100;
        int plain = GuardScreenLayout.contentBottom(line, false, 0);
        int withStatus = GuardScreenLayout.contentBottom(line, true, 0);
        int withBoth = GuardScreenLayout.contentBottom(line, true, 20);
        assertTrue(withStatus < plain);
        assertEquals(withStatus - 22, withBoth);
        assertEquals(plain - 22, GuardScreenLayout.contentBottom(line, false, 20));
    }

    @Test
    void previewIsExactlyAsTallAsTheFourArmourSlotFrames() {
        int firstFrameTop = GuardMenu.GEAR_Y - 1;
        int lastFrameBottom = GuardMenu.GEAR_Y + 3 * 18 + 16 + 1;
        assertEquals(firstFrameTop, GuardScreenLayout.armourTop(GuardMenu.GEAR_Y));
        assertEquals(lastFrameBottom - firstFrameTop, GuardScreenLayout.ARMOUR_H);
    }
}
