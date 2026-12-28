package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** Which edge rings the scroll draws, and which zone its status line names. */
class ScrollEdgesTest {
    private static final BlockPos C = new BlockPos(0, 64, 0);

    @Test
    void nearInnerOnly() {
        var r = PreviewScenes.rings(C, 96, 192, null, 90, 0.5);
        assertTrue(r.inner());
        assertFalse(r.outer());
    }

    @Test
    void nearOuterOnly() {
        var r = PreviewScenes.rings(C, 96, 192, null, 185, 0.5);
        assertFalse(r.inner());
        assertTrue(r.outer());
    }

    @Test
    void nearBothWhenTheyAreClose() {
        var r = PreviewScenes.rings(C, 96, 105, null, 100, 0.5);
        assertTrue(r.inner());
        assertTrue(r.outer());
    }

    @Test
    void farFromBoth() {
        var r = PreviewScenes.rings(C, 96, 192, null, 20, 0.5);
        assertFalse(r.inner());
        assertFalse(r.outer());
    }

    @Test
    void equalOrSmallerOuterGivesOneRing() {
        var equal = PreviewScenes.rings(C, 96, 96, null, 90, 0.5);
        assertFalse(equal.inner());
        assertTrue(equal.outer());
        assertFalse(PreviewScenes.distinctRings(96, 96));
        var smaller = PreviewScenes.rings(C, 96, 64, null, 60, 0.5);
        assertFalse(smaller.inner());
        assertTrue(smaller.outer());
        assertFalse(PreviewScenes.distinctRings(96, 64));
        assertTrue(PreviewScenes.distinctRings(96, 192));
    }

    @Test
    void zoneTextKey() {
        assertEquals("inside", PreviewScenes.zoneKey(C, 96, 50, 0.5));
        assertEquals("inside", PreviewScenes.zoneKey(C, 96, 96, 0.5));
        assertEquals("outskirts", PreviewScenes.zoneKey(C, 96, 120, 0.5));
    }
}
