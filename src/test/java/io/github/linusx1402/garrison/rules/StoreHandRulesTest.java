package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StoreHandRulesTest {
    @Test
    void hurtGuardWithEmptyHandEats() {
        assertTrue(StoreHandRules.shouldEat(true, true, true, false, false, true));
    }

    @Test
    void noEatingWhenNotHurtFullHandNoFoodOrInCombat() {
        assertFalse(StoreHandRules.shouldEat(false, true, true, false, false, true));
        assertFalse(StoreHandRules.shouldEat(true, false, true, false, false, true));
        assertFalse(StoreHandRules.shouldEat(true, true, false, false, false, true));
        assertFalse(StoreHandRules.shouldEat(true, true, true, true, false, true));
    }

    @Test
    void shieldWinsOverFoodForMeleeOnly() {
        assertFalse(StoreHandRules.shouldEat(true, true, true, false, true, true));
        assertTrue(StoreHandRules.shouldEat(true, true, true, false, true, false));
    }

    @Test
    void shieldOnlyForMeleeWithEmptyHand() {
        assertTrue(StoreHandRules.shouldEquipShield(true, true, false));
        assertFalse(StoreHandRules.shouldEquipShield(false, true, false));
        assertFalse(StoreHandRules.shouldEquipShield(true, false, false));
        assertFalse(StoreHandRules.shouldEquipShield(true, true, true));
    }
}
