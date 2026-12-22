package io.github.linusx1402.garrison.client.map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.linusx1402.garrison.client.screen.map.MapAreaSpans;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.RectArea;
import org.junit.jupiter.api.Test;

class MapAreaSpansTest {
    @Test
    void rectangleSpansAreExact() {
        RectArea r = RectArea.of(10, 60, -4, 14, 70, 2);
        assertArrayEquals(new int[] {10, 15}, MapAreaSpans.span(r, -4));
        assertArrayEquals(new int[] {10, 15}, MapAreaSpans.span(r, 2));
        assertNull(MapAreaSpans.span(r, -5));
        assertNull(MapAreaSpans.span(r, 3));
    }

    @Test
    void circleSpansMatchContains() {
        CircleArea c = CircleArea.of(-7, 20, 9, 60, 70);
        for (int z = 20 - 11; z <= 20 + 11; z++) {
            for (int x = -7 - 11; x <= -7 + 11; x++) {
                assertEquals(c.contains(x, 65, z), MapAreaSpans.covers(c, x, z), "x=" + x + " z=" + z);
            }
        }
    }

    @Test
    void singleBlockCircleIsOneColumn() {
        CircleArea c = CircleArea.of(3, 3, 0, 60, 60);
        assertArrayEquals(new int[] {3, 4}, MapAreaSpans.span(c, 3));
        assertNull(MapAreaSpans.span(c, 4));
    }
}
