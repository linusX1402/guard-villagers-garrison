package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.FoodRules.Candidate;
import java.util.List;
import org.junit.jupiter.api.Test;

class FoodRulesTest {
    @Test
    void onlyAnEmptyOffhandNeedsFood() {
        assertTrue(FoodRules.needsFood(true));
        assertFalse(FoodRules.needsFood(false));
    }

    @Test
    void cooldownHolds() {
        assertFalse(FoodRules.ready(999, 1000));
        assertTrue(FoodRules.ready(1000, 1000));
        assertTrue(FoodRules.ready(5, 0));
    }

    @Test
    void farmerGivesBreadFishermanFish() {
        assertEquals(FoodRules.Food.BREAD, FoodRules.foodFor("farmer", true));
        assertEquals(FoodRules.Food.COOKED_COD, FoodRules.foodFor("fisherman", false));
        assertEquals(FoodRules.Food.COOKED_SALMON, FoodRules.foodFor("fisherman", true));
        assertNull(FoodRules.foodFor("librarian", false));
        assertNull(FoodRules.foodFor("none", false));
    }

    @Test
    void picksNearestEligibleInZone() {
        List<Candidate> list = List.of(
                new Candidate("librarian", 1, true),
                new Candidate("farmer", 100, true),
                new Candidate("fisherman", 25, false),
                new Candidate("fisherman", 49, true),
                new Candidate("farmer", 30 * 30, true));
        assertEquals(3, FoodRules.pick(list, FoodRules.RANGE));
    }

    @Test
    void nothingBeyondRange() {
        assertEquals(-1, FoodRules.pick(List.of(new Candidate("farmer", 25 * 25, true)), FoodRules.RANGE));
        assertEquals(-1, FoodRules.pick(List.of(), FoodRules.RANGE));
    }
}
