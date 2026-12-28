package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.client.screen.TerritoryColours;
import org.junit.jupiter.api.Test;

class TerritoryColoursLightenTest {
    @Test
    void lightenMixesTowardsWhiteAndKeepsAlpha() {
        assertEquals(0x80FFFFFF, TerritoryColours.lighten(0x80FFFFFF, 0.5F));
        assertEquals(0xFF808080, TerritoryColours.lighten(0xFF000000, 0.5F));
        assertEquals(0xFF000000, TerritoryColours.lighten(0xFF000000, 0F));
        assertEquals(0xFFFFFFFF, TerritoryColours.lighten(0xFF123456, 1F));
    }
}
