package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class RowWidthsTest {
    @Test
    void longPairNamesAreShortenedEvenly() {
        assertArrayEquals(new int[] {30, 30}, RowWidths.evenShares(60, new int[] {50, 70}));
        assertArrayEquals(new int[] {20, 40}, RowWidths.evenShares(60, new int[] {20, 70}), "a short name keeps what it needs");
        assertArrayEquals(new int[] {10, 20}, RowWidths.evenShares(30, new int[] {10, 20}));
    }
}
