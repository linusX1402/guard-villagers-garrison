package io.github.linusx1402.garrison.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BellBuffRulesTest {
    private static final long COOLDOWN = 1200;

    @Test
    void needsRaidOrHostile() {
        assertFalse(BellBuffRules.shouldBuff(false, false, 100, BellBuffRules.NEVER, COOLDOWN));
        assertTrue(BellBuffRules.shouldBuff(true, false, 100, BellBuffRules.NEVER, COOLDOWN));
        assertTrue(BellBuffRules.shouldBuff(false, true, 100, BellBuffRules.NEVER, COOLDOWN));
    }

    @Test
    void cooldownBlocksUntilOver() {
        assertFalse(BellBuffRules.shouldBuff(true, true, 1000, 0, COOLDOWN));
        assertFalse(BellBuffRules.shouldBuff(true, true, 1199, 0, COOLDOWN));
        assertTrue(BellBuffRules.shouldBuff(true, true, 1200, 0, COOLDOWN));
    }

    @Test
    void lastBuffInTheFutureNeverBlocks() {
        assertTrue(BellBuffRules.shouldBuff(true, true, 10, 50_000, COOLDOWN));
    }

    @Test
    void zeroCooldownAlwaysAllows() {
        assertTrue(BellBuffRules.shouldBuff(true, false, 5, 5, 0));
    }
}
