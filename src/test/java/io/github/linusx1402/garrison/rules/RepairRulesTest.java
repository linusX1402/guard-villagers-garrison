package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RepairRulesTest {
    @Test
    void needsRepairBelowThresholdOnly() {
        assertTrue(RepairRules.needsRepair(76, 100, 0.25), "24% left");
        assertFalse(RepairRules.needsRepair(75, 100, 0.25), "exactly 25% left");
        assertFalse(RepairRules.needsRepair(10, 100, 0.25));
        assertTrue(RepairRules.needsRepair(100, 100, 0.25), "broken edge");
    }

    @Test
    void itemsWithoutDurabilityNeverNeedRepair() {
        assertFalse(RepairRules.needsRepair(0, 0, 0.25));
        assertFalse(RepairRules.needsRepair(5, 0, 1.0));
    }

    @Test
    void repairRestoresAFractionOfMaxDurability() {
        assertEquals(65, RepairRules.repairedDamage(90, 100, 0.25));
        assertEquals(250 - 63, RepairRules.repairedDamage(250, 250, 0.25), "rounds the restored amount up");
    }

    @Test
    void repairIsCappedAtFull() {
        assertEquals(0, RepairRules.repairedDamage(10, 100, 0.25));
        assertEquals(0, RepairRules.repairedDamage(0, 100, 0.25));
        assertEquals(0, RepairRules.repairedDamage(100, 100, 1.0));
    }

    @Test
    void repairLeavesItemsWithoutDurabilityAlone() {
        assertEquals(3, RepairRules.repairedDamage(3, 0, 0.25));
    }

    @Test
    void cooldownEdges() {
        assertFalse(RepairRules.ready(5999, 0, 6000));
        assertTrue(RepairRules.ready(6000, 0, 6000));
        assertTrue(RepairRules.ready(0, 0, 0));
        assertTrue(RepairRules.ready(100, -100000, 6000));
    }
}
