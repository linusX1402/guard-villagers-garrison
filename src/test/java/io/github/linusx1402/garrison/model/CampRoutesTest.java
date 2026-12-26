package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CampRoutesTest {
    @Test
    void blankNamesAreNumbered() {
        assertEquals("Camp route 1", CampRoutes.shown("", 0));
        assertEquals("Camp route 3", CampRoutes.shown("  ", 2));
        assertEquals("Camp route 2", CampRoutes.shown(null, 1));
    }

    @Test
    void theLegacyDefaultNameIsNumberedToo() {
        assertEquals("Camp route 1", CampRoutes.shown("Camp route", 0));
        assertEquals("Camp route 4", CampRoutes.shown("Camp route", 3));
    }

    @Test
    void realNamesStay() {
        assertEquals("Wall walk", CampRoutes.shown("Wall walk", 0));
        assertEquals("Camp route 2", CampRoutes.shown("Camp route 2", 5), "a stored numbered name is kept as is");
    }
}
