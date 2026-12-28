package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MoveRulesTest {
    @Test
    void moveInNeedsNearnessThenRoom() {
        assertEquals(MoveRules.Reason.OK, MoveRules.moveIn(true, 31, 32));
        assertEquals(MoveRules.Reason.FULL, MoveRules.moveIn(true, 32, 32), "at the cap is full");
        assertEquals(MoveRules.Reason.FULL, MoveRules.moveIn(true, 40, 32), "over the cap stays full");
        assertEquals(MoveRules.Reason.TOO_FAR, MoveRules.moveIn(false, 0, 32), "distance is checked first");
        assertEquals(MoveRules.Reason.FULL, MoveRules.moveIn(true, 0, 0), "cap 0 takes nobody");
    }

    @Test
    void moveOutNeedsAPersonalSlot() {
        assertEquals(MoveRules.Reason.OK, MoveRules.moveOut(7, 8));
        assertEquals(MoveRules.Reason.NO_SLOT, MoveRules.moveOut(8, 8));
        assertEquals(MoveRules.Reason.NO_SLOT, MoveRules.moveOut(9, 8));
    }

    @Test
    void convertChecksReputationThenSlot() {
        assertEquals(MoveRules.Convert.OK, MoveRules.convert(200, 200, 0, 8), "exactly the minimum is enough");
        assertEquals(MoveRules.Convert.NO_REPUTATION, MoveRules.convert(199.9, 200, 0, 8));
        assertEquals(MoveRules.Convert.NO_REPUTATION, MoveRules.convert(10, 200, 8, 8), "reputation is checked first");
        assertEquals(MoveRules.Convert.NO_SLOT, MoveRules.convert(500, 200, 8, 8));
    }

    @Test void ownedSettlementTakesGuardsFromManagersOnly() {
        assertEquals(MoveRules.Reason.NOT_MANAGER, MoveRules.moveIn(false, true, 0, 8), "checked before nearness and room");
        assertEquals(MoveRules.Reason.NOT_MANAGER, MoveRules.moveIn(false, false, 8, 8));
        assertEquals(MoveRules.Reason.OK, MoveRules.moveIn(true, true, 0, 8));
        assertEquals(MoveRules.Reason.TOO_FAR, MoveRules.moveIn(true, false, 0, 8));
        assertEquals(MoveRules.Reason.FULL, MoveRules.moveIn(true, true, 8, 8));
    }
}
