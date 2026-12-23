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
    void viewIsTheBoxWithMarginCentredAndSquare() {
        MapProjection p = new MapProjection(1000, 1000, 96, 1);
        // box 60 wide, 20 high around x 990..1050, z 1000..1020; margin 8 -> 76 wide, centred on the box
        MapProjection.View v = p.view(990, 1000, 1050, 1020, 8, 48);
        assertEquals(76, v.span());
        assertEquals(982, v.minX());
        assertEquals(1010 - 38, v.minZ());
        assertEquals(0.5, v.fractionX(1020), 1e-9);
        assertEquals(0.0, v.fractionX(982), 1e-9);
        assertEquals(1020, v.blockX(0.5));
        assertEquals(982, v.blockX(0.0));
    }

    @Test
    void viewHasAMinimumSpan() {
        MapProjection p = new MapProjection(0, 0, 96, 1);
        MapProjection.View v = p.view(0, 0, 1, 1, 8, 48);
        assertEquals(48, v.span());
        assertEquals(-24, v.minX());
        assertEquals(24.5 / 48, v.fractionX(0.5), 1e-9);
    }

    @Test
    void viewIsClampedToTheImage() {
        MapProjection p = new MapProjection(0, 0, 96, 1);
        // box far in the north-west corner: the view moves back inside
        MapProjection.View corner = p.view(-96, -96, -90, -90, 8, 48);
        assertEquals(-96, corner.minX());
        assertEquals(-96, corner.minZ());
        MapProjection.View east = p.view(90, 0, 96, 6, 8, 48);
        assertEquals(96 - 48, east.minX());
        // a box wider than the image shows the whole image
        MapProjection.View all = p.view(-500, -10, 500, 10, 8, 48);
        assertEquals(192, all.span());
        assertEquals(-96, all.minX());
        assertEquals(p.fullView(), all);
    }

    @Test
    void viewSpanIsAMultipleOfBlocksPerPixel() {
        MapProjection p = new MapProjection(0, 0, 96, 4);
        assertEquals(0, p.view(0, 0, 3, 3, 8, 50).span() % 4);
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

    @Test
    void viewOfABoxIncludesBothCornersAndZoomsToIt() {
        MapProjection p = new MapProjection(1000, 1000, 96, 1);
        MapProjection.Box box = new MapProjection.Box();
        box.include(1010, 1000);
        box.include(1040, 1020);
        box.include(1020, 1010);
        MapProjection.View v = p.view(box, 8, 48);
        // 31 x 21 blocks plus 8 on each side is 47 x 37: the minimum span of 48 wins, centred on the box
        assertEquals(48, v.span());
        assertEquals(1001, v.minX());
        assertEquals(1, v.fractionX(v.minX() + 48), 1e-9);
        // a second box far away gives a different view, so the selection decides what is shown
        MapProjection.Box other = new MapProjection.Box();
        other.include(940, 1040);
        other.include(1000, 1060);
        assertEquals(77, p.view(other, 8, 48).span());
    }

    @Test
    void zoomKeepsTheAnchorInPlace() {
        MapProjection p = new MapProjection(0, 0, 96, 1);
        MapProjection.View v = new MapProjection.View(-40, -40, 80);
        // anchor at a quarter across: stays at a quarter across after zooming in
        MapProjection.View in = p.zoom(v, 0.5, -20, -20, 16);
        assertEquals(40, in.span());
        assertEquals(0.25, in.fractionX(-20), 1e-9);
        assertEquals(0.25, in.fractionZ(-20), 1e-9);
    }

    @Test
    void zoomIsClampedToTheMinimumAndTheImage() {
        MapProjection p = new MapProjection(0, 0, 96, 1);
        MapProjection.View v = new MapProjection.View(-10, -10, 20);
        assertEquals(16, p.zoom(v, 0.1, 0, 0, 16).span());
        // zooming far out shows the whole image, never more, and stays inside it
        MapProjection.View out = p.zoom(v, 100, 0, 0, 16);
        assertEquals(192, out.span());
        assertEquals(-96, out.minX());
        assertEquals(-96, out.minZ());
        // near an edge, the zoomed-out view is pushed back inside
        MapProjection.View edge = p.zoom(new MapProjection.View(56, 56, 40), 2, 90, 90, 16);
        assertEquals(80, edge.span());
        assertEquals(96 - 80, edge.minX());
    }

    @Test
    void panStopsAtTheImageEdge() {
        MapProjection p = new MapProjection(0, 0, 96, 1);
        MapProjection.View v = new MapProjection.View(-20, -20, 40);
        assertEquals(new MapProjection.View(-15, -25, 40), p.pan(v, 5, -5));
        assertEquals(new MapProjection.View(56, -96, 40), p.pan(v, 500, -500));
    }
}
