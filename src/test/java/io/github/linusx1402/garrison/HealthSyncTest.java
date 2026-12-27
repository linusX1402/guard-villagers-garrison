package io.github.linusx1402.garrison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.HealthSync;
import org.junit.jupiter.api.Test;

class HealthSyncTest {
    @Test
    void fullHealthStaysFull() {
        var r = HealthSync.plan(20, 20, 20, 30);
        assertEquals(30, r.base(), 1e-9);
        assertEquals(30, r.health(), 1e-9);
    }

    @Test
    void hurtGuardKeepsItsRatio() {
        var r = HealthSync.plan(20, 20, 10, 30);
        assertEquals(15, r.health(), 1e-9);
    }

    @Test
    void secondRunChangesNothing() {
        var r = HealthSync.plan(20, 20, 10, 30);
        var again = HealthSync.plan(r.base(), r.base(), r.health(), 30);
        assertEquals(r, again);
    }

    @Test
    void hardBonus() {
        assertEquals(35, HealthSync.desired(30, 5, true), 1e-9);
        assertEquals(30, HealthSync.desired(30, 5, false), 1e-9);
        assertEquals(30, HealthSync.desired(30, 0, true), 1e-9);
        assertEquals(35, HealthSync.plan(30, 30, 30, 35).health(), 1e-9);
    }

    @Test
    void modifiersCountInTheRatio() {
        // base 20 + 10 from a modifier = 30 max, health 15: ratio 0.5, new max 40 -> 20.
        assertEquals(20, HealthSync.plan(20, 30, 15, 30).health(), 1e-9);
    }

    @Test
    void tinyHealthStaysAboveZero() {
        assertTrue(HealthSync.plan(20, 20, 0.0, 30).health() > 0);
        assertTrue(HealthSync.plan(20, 20, 1e-12, 30).health() > 0);
    }
}
