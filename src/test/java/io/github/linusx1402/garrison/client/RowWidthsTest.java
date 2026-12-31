package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RowWidthsTest {
    @Test
    void shortNameKeepsItsWidthAndPlaceGetsTheRest() {
        var s = RowWidths.split(100, 30, 80, 4);
        assertEquals(30, s.name());
        assertEquals(66, s.place());
    }

    @Test
    void longNameIsCappedAtFiftyEightPercent() {
        var s = RowWidths.split(100, 90, 90, 4);
        assertEquals(58, s.name());
        assertEquals(38, s.place());
    }

    @Test
    void placeIsLeftOutWhenLessThanTwentyFourPixelsRemain() {
        var s = RowWidths.split(60, 50, 40, 4);
        assertEquals(0, s.place());
        assertEquals(50, s.name(), "the name may then use what it needs");
        assertEquals(60, RowWidths.split(60, 90, 40, 4).name(), "but never more than the free width");
    }

    @Test
    void nothingFreeMeansNothingDrawn() {
        assertEquals(new RowWidths.Split(0, 0), RowWidths.split(0, 20, 20, 4));
    }

    @Test
    void longPairNamesAreShortenedEvenly() {
        assertArrayEquals(new int[] {30, 30}, RowWidths.evenShares(60, new int[] {50, 70}));
        assertArrayEquals(new int[] {20, 40}, RowWidths.evenShares(60, new int[] {20, 70}), "a short name keeps what it needs");
        assertArrayEquals(new int[] {10, 20}, RowWidths.evenShares(30, new int[] {10, 20}));
    }
}
