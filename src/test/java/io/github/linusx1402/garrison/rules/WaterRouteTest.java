package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WaterRouteTest {
    @Test
    void dryPathPasses() {
        assertFalse(WaterRoute.tooWet(10, i -> false, WaterRoute.MAX_WET_NODES));
    }

    @Test
    void aFordOfTwoWetNodesPasses() {
        assertFalse(WaterRoute.tooWet(10, i -> i == 4 || i == 5, 2));
    }

    @Test
    void threeWetNodesAreTooWet() {
        assertTrue(WaterRoute.tooWet(10, i -> i >= 3 && i <= 5, 2));
    }

    @Test
    void emptyPathPasses() {
        assertFalse(WaterRoute.tooWet(0, i -> true, 2));
    }

    @Test
    void leadingWetRunIsIgnored() {
        assertFalse(WaterRoute.tooWet(12, i -> i < 6, 2));
    }

    @Test
    void wetNodesAfterTheLeadingRunStillCount() {
        assertTrue(WaterRoute.tooWet(14, i -> i < 4 || i >= 7 && i <= 9, 2));
    }
}
