package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScrolledContentTest {
    private static final int TOP = 40, BOTTOM = 200;

    @Test
    void aWidgetOnePixelOverTheEdgeStaysAndIsCut() {
        assertTrue(ScrolledContent.shows(39, 90, TOP, BOTTOM));
        assertTrue(ScrolledContent.cut(39, 90, TOP, BOTTOM));
        assertTrue(ScrolledContent.shows(150, 201, TOP, BOTTOM));
        assertTrue(ScrolledContent.cut(150, 201, TOP, BOTTOM));
    }

    @Test
    void aWidgetTallerThanTheColumnStays() {
        assertTrue(ScrolledContent.shows(0, 400, TOP, BOTTOM));
    }

    @Test
    void whollyInsideIsNotCutAndWhollyOutsideIsHidden() {
        assertFalse(ScrolledContent.cut(40, 200, TOP, BOTTOM));
        assertFalse(ScrolledContent.shows(10, 40, TOP, BOTTOM));
        assertFalse(ScrolledContent.shows(200, 220, TOP, BOTTOM));
    }

    @Test
    void scrollEndsAtTheLastWidget() {
        assertEquals(60, ScrolledContent.maxScroll(260, BOTTOM));
        assertEquals(0, ScrolledContent.maxScroll(150, BOTTOM));
    }
}
