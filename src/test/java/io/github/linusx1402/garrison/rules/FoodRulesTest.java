package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.FoodRules.Candidate;
import java.util.List;
import org.junit.jupiter.api.Test;

class FoodRulesTest {
    @Test
    void foodWantedOnlyWithRoomAndNoFood() {
        assertTrue(FoodRules.needsFood(false, true));
        assertFalse(FoodRules.needsFood(true, true));
        assertFalse(FoodRules.needsFood(false, false));
    }

    @Test
    void arrowsWantedOnlyForRangedWithRoomAndNoArrows() {
        assertTrue(FoodRules.needsArrows(true, 4, false, true));
        assertFalse(FoodRules.needsArrows(false, 4, false, true));
        assertFalse(FoodRules.needsArrows(true, 0, false, true));
        assertFalse(FoodRules.needsArrows(true, 4, true, true));
        assertFalse(FoodRules.needsArrows(true, 4, false, false));
    }

    @Test
    void arrowCountIsTrimmedToWhatRemains() {
        assertEquals(4, FoodRules.arrowsToGive(6, 4));
        assertEquals(2, FoodRules.arrowsToGive(2, 4));
        assertEquals(0, FoodRules.arrowsToGive(3, 0));
        assertEquals(0, FoodRules.arrowsToGive(3, -1));
    }

    @Test
    void cooldownHolds() {
        assertFalse(FoodRules.ready(999, 1000));
        assertTrue(FoodRules.ready(1000, 1000));
        assertTrue(FoodRules.ready(5, 0));
    }

    @Test
    void onlyFarmerAndFishermanGiveFood() {
        assertTrue(FoodRules.givesFood("farmer"));
        assertTrue(FoodRules.givesFood("fisherman"));
        assertFalse(FoodRules.givesFood("librarian"));
        assertFalse(FoodRules.givesFood("fletcher"));
        assertFalse(FoodRules.givesFood("none"));
    }

    // Bread 5/6.0, baked potato 5/6.0, carrot 3/3.6, cookie 2/0.4, cooked cod 5/6.0, cooked salmon 6/9.6.
    @Test
    void betterFoodRanksNutritionThenSaturationThenSold() {
        assertTrue(FoodRules.betterFood(5, 6.0f, false, 3, 3.6f, true), "bread before carrots");
        assertFalse(FoodRules.betterFood(3, 3.6f, true, 5, 6.0f, false));
        assertTrue(FoodRules.betterFood(6, 9.6f, false, 5, 6.0f, true), "salmon before bread");
        assertTrue(FoodRules.betterFood(5, 7.0f, false, 5, 6.0f, true), "same nutrition: saturation");
        assertTrue(FoodRules.betterFood(5, 6.0f, true, 5, 6.0f, false), "equal: sold before carried");
        assertFalse(FoodRules.betterFood(5, 6.0f, false, 5, 6.0f, true));
        assertFalse(FoodRules.betterFood(5, 6.0f, true, 5, 6.0f, true), "equal and both sold: the first stays");
        assertTrue(FoodRules.betterFood(5, 6.0f, false, 2, 0.4f, true), "a carried loaf before a sold cookie");
    }

    @Test
    void onlyTheFletcherGivesArrows() {
        assertTrue(FoodRules.givesArrows("fletcher"));
        assertFalse(FoodRules.givesArrows("farmer"));
        assertFalse(FoodRules.givesArrows("none"));
    }

    @Test
    void picksNearestEligibleInZone() {
        List<Candidate> list = List.of(
                new Candidate("librarian", 1, true, true),
                new Candidate("farmer", 100, true, true),
                new Candidate("fisherman", 25, false, true),
                new Candidate("fisherman", 49, true, true),
                new Candidate("farmer", 30 * 30, true, true));
        assertEquals(3, FoodRules.pick(list, FoodRules.RANGE));
    }

    @Test
    void supplierDependsOnWhatIsNeeded() {
        List<Candidate> list = List.of(
                new Candidate("fletcher", 25, true, true),
                new Candidate("farmer", 100, true, true),
                new Candidate("fletcher", 4, false, true));
        assertEquals(0, FoodRules.pick(list, FoodRules.RANGE, false, true));
        assertEquals(1, FoodRules.pick(list, FoodRules.RANGE, true, false));
        assertEquals(0, FoodRules.pick(list, FoodRules.RANGE, true, true));
        assertEquals(-1, FoodRules.pick(list, FoodRules.RANGE, false, false));
        assertEquals(-1, FoodRules.pick(List.of(new Candidate("fletcher", 4, true, true)), FoodRules.RANGE));
    }

    @Test
    void villagerWithoutFoodIsNoCandidate() {
        List<Candidate> list = List.of(
                new Candidate("fisherman", 9, true, false),
                new Candidate("farmer", 100, true, true));
        assertEquals(1, FoodRules.pick(list, FoodRules.RANGE));
        assertEquals(-1, FoodRules.pick(List.of(new Candidate("farmer", 9, true, false)), FoodRules.RANGE));
        assertEquals(0, FoodRules.pick(List.of(new Candidate("fletcher", 9, true, false)), FoodRules.RANGE, false, true), "a fletcher needs no stock");
    }

    @Test
    void nothingBeyondRange() {
        assertEquals(-1, FoodRules.pick(List.of(new Candidate("farmer", 25 * 25, true, true)), FoodRules.RANGE));
        assertEquals(-1, FoodRules.pick(List.of(), FoodRules.RANGE));
    }
}
