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
    void farmerGivesBreadFishermanFish() {
        assertEquals(FoodRules.Food.BREAD, FoodRules.foodFor("farmer", true));
        assertEquals(FoodRules.Food.COOKED_COD, FoodRules.foodFor("fisherman", false));
        assertEquals(FoodRules.Food.COOKED_SALMON, FoodRules.foodFor("fisherman", true));
        assertNull(FoodRules.foodFor("librarian", false));
        assertNull(FoodRules.foodFor("fletcher", false));
        assertNull(FoodRules.foodFor("none", false));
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
                new Candidate("librarian", 1, true),
                new Candidate("farmer", 100, true),
                new Candidate("fisherman", 25, false),
                new Candidate("fisherman", 49, true),
                new Candidate("farmer", 30 * 30, true));
        assertEquals(3, FoodRules.pick(list, FoodRules.RANGE));
    }

    @Test
    void supplierDependsOnWhatIsNeeded() {
        List<Candidate> list = List.of(
                new Candidate("fletcher", 25, true),
                new Candidate("farmer", 100, true),
                new Candidate("fletcher", 4, false));
        assertEquals(0, FoodRules.pick(list, FoodRules.RANGE, false, true));
        assertEquals(1, FoodRules.pick(list, FoodRules.RANGE, true, false));
        assertEquals(0, FoodRules.pick(list, FoodRules.RANGE, true, true));
        assertEquals(-1, FoodRules.pick(list, FoodRules.RANGE, false, false));
        assertEquals(-1, FoodRules.pick(List.of(new Candidate("fletcher", 4, true)), FoodRules.RANGE));
    }

    @Test
    void nothingBeyondRange() {
        assertEquals(-1, FoodRules.pick(List.of(new Candidate("farmer", 25 * 25, true)), FoodRules.RANGE));
        assertEquals(-1, FoodRules.pick(List.of(), FoodRules.RANGE));
    }
}
