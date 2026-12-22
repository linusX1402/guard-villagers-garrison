package io.github.linusx1402.garrison.client.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.map.MapProjection;
import io.github.linusx1402.garrison.client.screen.map.MapShading;
import io.github.linusx1402.garrison.client.screen.map.MapShading.Shade;
import org.junit.jupiter.api.Test;

class MapMathTest {
    @Test
    void centreMapsToTheMiddle() {
        MapProjection p = new MapProjection(1000, -500, 96, 1);
        assertEquals(192, p.size());
        assertEquals(96.0, p.pixelX(1000));
        assertEquals(96.0, p.pixelZ(-500));
        assertEquals(0.0, p.pixelX(904));
        assertEquals(192.0, p.pixelX(1096));
    }

    @Test
    void boundsAreHalfOpen() {
        MapProjection p = new MapProjection(0, 0, 96, 1);
        assertTrue(p.contains(-96, -96));
        assertTrue(p.contains(95, 95));
        assertFalse(p.contains(96, 0));
        assertFalse(p.contains(0, -97));
        assertEquals(-96, p.worldX(0));
        assertEquals(95, p.worldZ(191));
    }

    @Test
    void blocksPerPixelScalesTheImage() {
        MapProjection p = new MapProjection(0, 0, 96, 2);
        assertEquals(96, p.size());
        assertEquals(48.0, p.pixelX(0));
        assertEquals(0, p.worldX(48));
        assertEquals(-96, p.worldX(0));
        assertEquals(1.0, p.pixelX(-94));
        assertThrows(IllegalArgumentException.class, () -> new MapProjection(0, 0, 95, 4));
        assertThrows(IllegalArgumentException.class, () -> new MapProjection(0, 0, 0, 1));
    }

    @Test
    void landBrightnessFollowsTheNorthNeighbour() {
        // (px + pz) even: dither -0.2, odd: +0.2
        assertEquals(Shade.NORMAL, MapShading.land(64, 64, 0, 0));
        assertEquals(Shade.NORMAL, MapShading.land(64, 64, 1, 0));
        assertEquals(Shade.HIGH, MapShading.land(66, 64, 0, 0));   // +1.6 - 0.2
        assertEquals(Shade.LOW, MapShading.land(62, 64, 1, 0));    // -1.6 + 0.2
        assertEquals(Shade.HIGH, MapShading.land(65, 64, 1, 0));   // 0.8 + 0.2 = 1.0
        assertEquals(Shade.LOW, MapShading.land(63, 64, 0, 0));    // -0.8 - 0.2
    }

    @Test
    void waterGetsDarkerWithDepth() {
        assertEquals(Shade.HIGH, MapShading.water(1, 0, 0));
        assertEquals(Shade.NORMAL, MapShading.water(5, 0, 0));
        assertEquals(Shade.NORMAL, MapShading.water(7, 0, 0));
        assertEquals(Shade.LOW, MapShading.water(10, 0, 0));
        assertEquals(Shade.NORMAL, MapShading.water(3, 1, 0)); // 0.3 + 0.2 = 0.5
    }
}
