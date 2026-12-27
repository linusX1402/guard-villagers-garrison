package io.github.linusx1402.garrison.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClericRaidRulesTest {
    @Test
    void limitIsOriginalOutsideRaids() {
        assertEquals(3, ClericRaidRules.limit(false, 15, 3));
    }

    @Test
    void limitIsUnlimitedInRaid() {
        assertEquals(Integer.MAX_VALUE, ClericRaidRules.limit(true, 15, 3));
    }

    @Test
    void featureOffKeepsBaseRules() {
        assertFalse(ClericRaidRules.applies(true, 0));
        assertEquals(3, ClericRaidRules.limit(true, 0, 3));
    }

    @Test
    void gateWaitsTheConfiguredSeconds() {
        assertTrue(ClericRaidRules.ready(ClericRaidRules.NEVER, 0, 15));
        assertFalse(ClericRaidRules.ready(100, 399, 15));
        assertTrue(ClericRaidRules.ready(100, 400, 15));
    }

    @Test
    void gateIgnoresFutureStamp() {
        assertTrue(ClericRaidRules.ready(90_000, 10, 15));
    }
}
