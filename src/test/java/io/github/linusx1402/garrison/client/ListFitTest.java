package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ListFitTest {
    @Test
    void roomyKeepsNormalRows() {
        assertEquals(33, ListFit.rowHeight(200, 14, 33, 23, 2));
        assertEquals(33, ListFit.rowHeight(80, 14, 33, 23, 2));
    }

    @Test
    void tightUsesCompactRowsAndTwoFit() {
        int h = ListFit.rowHeight(64, 14, 33, 23, 2);
        assertEquals(23, h);
        assertEquals(true, 14 + 2 * h <= 64);
    }

    @Test
    void offsetKeepsAVisibleSelectionAndMovesToAHiddenOne() {
        assertEquals(0, ListFit.offsetFor(1, 0, 2));
        assertEquals(5, ListFit.offsetFor(5, 0, 2));
        assertEquals(0, ListFit.offsetFor(1, 3, 2));
        assertEquals(4, ListFit.offsetFor(4, 7, 2));
    }
}
