package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class IconLineTest {
    @Test
    void emeraldCentreIsHalfTheBoxBecauseTheTextureIsSymmetric() {
        assertEquals(6.0F, IconLine.emeraldCentre(12), 1e-6F);
    }

    @Test
    void visibleEmeraldCentresOnTheDigits() {
        float top = IconLine.emeraldTop(100, 12);
        assertEquals(97.5F, top, 1e-6F);
        // visible emerald centre == visible digit centre (line top + 3.5)
        assertEquals(100 + 3.5F, top + IconLine.emeraldCentre(12), 1e-6F);
    }
}
