package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FootingTest {
    @Test
    void fullBlockCounts() {
        assertTrue(Footing.isNearFull(0, 1, 0, 1, 1.0));
    }

    @Test
    void soulSandCounts() {
        assertTrue(Footing.isNearFull(0, 1, 0, 1, 0.875));
    }

    @Test
    void dirtPathCounts() {
        assertTrue(Footing.isNearFull(0, 1, 0, 1, 0.9375));
    }

    @Test
    void honeyBlockCounts() {
        assertTrue(Footing.isNearFull(1.0 / 16, 15.0 / 16, 1.0 / 16, 15.0 / 16, 0.9375));
    }

    @Test
    void bottomSlabIsRefused() {
        assertFalse(Footing.isNearFull(0, 1, 0, 1, 0.5));
    }

    @Test
    void carpetIsRefused() {
        assertFalse(Footing.isNearFull(0, 1, 0, 1, 0.0625));
    }

    @Test
    void fenceIsRefused() {
        assertFalse(Footing.isNearFull(0.375, 0.625, 0.375, 0.625, 1.5));
    }

    @Test
    void tallBlockIsRefused() {
        assertFalse(Footing.isNearFull(0, 1, 0, 1, 1.5));
    }

    @Test
    void narrowFootprintIsRefused() {
        assertFalse(Footing.isNearFull(0.25, 0.75, 0, 1, 1.0));
        assertFalse(Footing.isNearFull(0, 1, 0, 0.5, 1.0));
    }

    @Test
    void thresholdsAreInclusive() {
        assertTrue(Footing.isNearFull(0, 1, 0, 1, 0.75));
        assertFalse(Footing.isNearFull(0, 1, 0, 1, 0.74));
    }
}
