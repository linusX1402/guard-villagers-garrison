package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.rules.RecruitRules.Reason;
import org.junit.jupiter.api.Test;

class RecruitRulesTest {
    private static final double MIN = 150;
    private static final int CAP = 8;

    /** Everything fine except what a test changes: a village guard, 200 reputation, 3 of 8 slots, 20 emeralds, cost 8. */
    private static Reason check(boolean village, double reputation, int personal, int emeralds, int cost, boolean creative) {
        return RecruitRules.check(village, reputation, MIN, personal, CAP, emeralds, cost, creative);
    }

    @Test
    void costGrowsPerGuardOwnedFromThere() {
        assertEquals(8, RecruitRules.cost(0, 8, 4));
        assertEquals(12, RecruitRules.cost(1, 8, 4));
        assertEquals(28, RecruitRules.cost(5, 8, 4));
        assertEquals(0, RecruitRules.cost(5, 0, 0), "base and step 0: free");
        assertEquals(20, RecruitRules.cost(5, 0, 4), "base 0");
        assertEquals(8, RecruitRules.cost(5, 8, 0), "step 0");
        assertEquals(Integer.MAX_VALUE, RecruitRules.cost(Integer.MAX_VALUE, 2304, 576), "saturates");
    }

    @Test
    void eachFailingConditionAlone() {
        assertEquals(Reason.OK, check(true, 200, 3, 20, 8, false));
        assertEquals(Reason.NOT_RECRUITABLE, check(false, 200, 3, 20, 8, false));
        assertEquals(Reason.NO_REPUTATION, check(true, 149, 3, 20, 8, false));
        assertEquals(Reason.NO_REPUTATION, check(true, 149.99, 3, 20, 8, false));
        assertEquals(Reason.OK, check(true, 150, 3, 20, 8, false), "exactly the minimum is enough");
        assertEquals(Reason.NO_SLOT, check(true, 200, CAP, 20, 8, false));
        assertEquals(Reason.NO_EMERALDS, check(true, 200, 3, 7, 8, false));
        assertEquals(Reason.OK, check(true, 200, 3, 8, 8, false), "exactly the cost is enough");
    }

    @Test
    void twoFailuresGiveTheEarlierOne() {
        assertEquals(Reason.NOT_RECRUITABLE, check(false, 0, CAP, 0, 8, false));
        assertEquals(Reason.NO_REPUTATION, check(true, 0, CAP, 20, 8, false));
        assertEquals(Reason.NO_REPUTATION, check(true, 0, 3, 0, 8, false));
        assertEquals(Reason.NO_SLOT, check(true, 200, CAP, 0, 8, false));
    }

    @Test
    void slotBoundary() {
        assertEquals(Reason.OK, check(true, 200, CAP - 1, 20, 8, false), "cap - 1: one slot left");
        assertEquals(Reason.NO_SLOT, check(true, 200, CAP, 20, 8, false), "at the cap");
        assertEquals(Reason.NO_SLOT, check(true, 200, CAP + 3, 20, 8, false), "over the cap (old worlds)");
        assertEquals(Reason.NO_SLOT, RecruitRules.check(true, 200, MIN, 0, 0, 20, 8, false), "cap 0");
    }

    @Test
    void creativePaysNothingButOtherwiseChecks() {
        assertEquals(Reason.OK, check(true, 200, 3, 0, 8, true));
        assertEquals(Reason.NO_REPUTATION, check(true, 10, 3, 0, 8, true));
        assertEquals(Reason.NO_SLOT, check(true, 200, CAP, 0, 8, true));
        assertEquals(Reason.NOT_RECRUITABLE, check(false, 200, 3, 0, 8, true));
    }
}
