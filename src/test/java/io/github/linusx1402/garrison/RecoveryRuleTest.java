package io.github.linusx1402.garrison;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.RecoveryRule;
import org.junit.jupiter.api.Test;

class RecoveryRuleTest {
    @Test
    void waitsForTheDelay() {
        assertFalse(RecoveryRule.ready(1199, 1000, 10));
        assertTrue(RecoveryRule.ready(1200, 1000, 10));
        assertTrue(RecoveryRule.ready(5000, 1000, 10));
    }
}
