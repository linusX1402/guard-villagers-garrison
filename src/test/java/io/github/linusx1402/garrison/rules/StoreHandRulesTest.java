package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StoreHandRulesTest {
    @Test
    void hurtGuardWithFoodEats() {
        assertTrue(StoreHandRules.shouldEat(true, true, false, false));
    }

    @Test
    void noEatingWhenNotHurtNoFoodInCombatOrUsingAnItem() {
        assertFalse(StoreHandRules.shouldEat(false, true, false, false));
        assertFalse(StoreHandRules.shouldEat(true, false, false, false));
        assertFalse(StoreHandRules.shouldEat(true, true, true, false));
        assertFalse(StoreHandRules.shouldEat(true, true, false, true));
    }

    @Test
    void shieldOnlyForMeleeWithEmptyHand() {
        assertTrue(StoreHandRules.shouldEquipShield(true, true, false));
        assertFalse(StoreHandRules.shouldEquipShield(false, true, false));
        assertFalse(StoreHandRules.shouldEquipShield(true, false, false));
        assertFalse(StoreHandRules.shouldEquipShield(true, true, true));
    }
}
