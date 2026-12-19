package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class AreaTest {
    @Test
    void rectContainsEdgesAndNegatives() {
        RectArea r = RectArea.of(-5, 60, -5, 4, 70, 4);
        assertTrue(r.contains(-5, 60, -5));
        assertTrue(r.contains(4, 70, 4));
        assertTrue(r.contains(0, 65, 0));
        assertFalse(r.contains(5, 65, 0));
        assertFalse(r.contains(-6, 65, 0));
        assertFalse(r.contains(0, 71, 0));
        assertFalse(r.contains(0, 59, 0));
    }

    @Test
    void rectNormalisesCorners() {
        RectArea r = RectArea.of(4, 70, 4, -5, 60, -5);
        assertEquals(new RectArea(-5, 60, -5, 4, 70, 4), r);
    }

    @Test
    void rectDistance() {
        RectArea r = RectArea.of(0, 0, 0, 10, 10, 10);
        assertEquals(0, r.distance(5, 5, 5));
        assertEquals(0, r.distance(10, 10, 10));
        assertEquals(3, r.distance(13, 5, 5), 1e-9);
        assertEquals(5, r.distance(13, 5, 14), 1e-9); // 3-4-5
        assertEquals(3, r.distance(-3, 5, 5), 1e-9);
        assertEquals(Math.sqrt(3), r.distance(-1, -1, -1), 1e-9);
    }

    @Test
    void circleContainsBoundaryIncluded() {
        CircleArea c = CircleArea.of(-10, -10, 5, 60, 70);
        assertTrue(c.contains(-10, 65, -10));
        assertTrue(c.contains(-5, 65, -10)); // offset exactly radius
        assertTrue(c.contains(-15, 65, -10));
        assertTrue(c.contains(-13, 65, -6)); // 3-4-5 on the boundary
        assertFalse(c.contains(-4, 65, -10));
        assertFalse(c.contains(-12, 65, -5)); // offsets (-2, 5): 29 > 25
        assertFalse(c.contains(-10, 71, -10));
        assertTrue(c.contains(-10, 60, -10));
        assertFalse(c.contains(-10, 59, -10));
    }

    @Test
    void circleRadiusZeroAndNormalisation() {
        CircleArea c = CircleArea.of(0, 0, -3, 70, 60);
        assertEquals(0, c.radius());
        assertEquals(60, c.minY());
        assertEquals(70, c.maxY());
        assertTrue(c.contains(0, 65, 0));
        assertFalse(c.contains(1, 65, 0));
    }

    @Test
    void circleDistance() {
        CircleArea c = CircleArea.of(0, 0, 5, 0, 10);
        assertEquals(0, c.distance(3, 5, 4));
        assertEquals(5, c.distance(10, 5, 0), 1e-9);
        assertEquals(5, c.distance(0, 15, 0), 1e-9);
        assertEquals(Math.sqrt(2 * 2 + 3 * 3), c.distance(7, 13, 0), 1e-9);
        assertEquals(1, c.distance(-6, 5, 0), 1e-9);
    }

    @Test
    void territoryUnion() {
        Territory empty = Territory.create(UUID.randomUUID(), "t", UUID.randomUUID(), UUID.randomUUID());
        assertFalse(empty.contains(0, 0, 0));
        assertEquals(Double.POSITIVE_INFINITY, empty.distance(0, 0, 0));

        Territory t = empty.withAreas(List.of(
                new AreaEntry(UUID.randomUUID(), RectArea.of(0, 0, 0, 10, 10, 10)),
                new AreaEntry(UUID.randomUUID(), CircleArea.of(-20, -20, 4, 0, 10))));
        assertTrue(t.contains(5, 5, 5));
        assertTrue(t.contains(-20, 5, -16));
        assertFalse(t.contains(-10, 5, -10));
        assertEquals(0, t.distance(-20, 5, -20));
        assertEquals(2, t.distance(12, 5, 5), 1e-9);
        assertEquals(1, t.distance(-25, 5, -20), 1e-9); // nearer to the circle
        assertEquals(t.distance(-25, 5, -20), Math.min(
                t.areas().get(0).area().distance(-25, 5, -20), t.areas().get(1).area().distance(-25, 5, -20)));
        assertNotNull(new BlockPos(0, 0, 0));
    }
}
