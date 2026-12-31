package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.ShieldRule.Step;
import io.github.linusx1402.garrison.rules.ShieldRule.Verdict;
import org.junit.jupiter.api.Test;

class ShieldRuleTest {
    @Test
    void noRangedThreatLeavesBaseResult() {
        assertEquals(Verdict.DEFER, ShieldRule.decide(false, false, true, 100, 105).verdict());
    }

    @Test
    void cooldownAfterSwingLeavesBaseResultAndClearsHold() {
        Step s = ShieldRule.decide(true, true, true, 100, 105);
        assertEquals(Verdict.DEFER, s.verdict());
        assertEquals(0, s.holdUntil());
    }

    @Test
    void shotComingRaisesAndSetsHold() {
        Step s = ShieldRule.decide(true, false, true, 100, 0);
        assertEquals(Verdict.RAISE, s.verdict());
        assertEquals(100 + ShieldRule.HOLD_TICKS, s.holdUntil());
    }

    @Test
    void heldForTenTicksAfterLastReasonThenLowered() {
        Step raised = ShieldRule.decide(true, false, true, 100, 0);
        for (long t = 101; t < 100 + ShieldRule.HOLD_TICKS; t++) {
            assertEquals(Verdict.RAISE, ShieldRule.decide(true, false, false, t, raised.holdUntil()).verdict(), "tick " + t);
        }
        assertEquals(Verdict.LOWER, ShieldRule.decide(true, false, false, 100 + ShieldRule.HOLD_TICKS, raised.holdUntil()).verdict());
    }

    @Test
    void noShotAtAnyDistanceLowersSoNoGapAtFourToFiveBlocks() {
        // The base mod would drop the shield between 4 and 5 blocks; with a ranged threat and no shot it is simply down.
        assertEquals(Verdict.LOWER, ShieldRule.decide(true, false, false, 100, 0).verdict());
    }

    @Test
    void permanentlyDrawnBowNeverLocksTheGuard() {
        // Shield up whenever a shot is coming, but after every swing the cooldown hands over to the base result (down).
        long hold = 0;
        for (int round = 0; round < 3; round++) {
            Step up = ShieldRule.decide(true, false, true, 100 + round * 20L, hold);
            assertEquals(Verdict.RAISE, up.verdict());
            Step swing = ShieldRule.decide(true, true, true, 105 + round * 20L, up.holdUntil());
            assertEquals(Verdict.DEFER, swing.verdict());
            hold = swing.holdUntil();
            assertEquals(0, hold);
        }
    }

    @Test
    void facingThreatExceptInStrikeRange() {
        assertTrue(ShieldRule.faceThreat(true, false));
        assertFalse(ShieldRule.faceThreat(true, true));
        assertFalse(ShieldRule.faceThreat(false, false));
    }

    @Test
    void projectileArrival() {
        // from 5 blocks away at 1 block per tick: arrives in 5 ticks
        assertTrue(ShieldRule.arrives(0, 0, 0, 1, 0, 0, 5, 0, 0, 1.5, 10));
        // too far for the look-ahead
        assertFalse(ShieldRule.arrives(0, 0, 0, 1, 0, 0, 30, 0, 0, 1.5, 10));
        // flying away
        assertFalse(ShieldRule.arrives(0, 0, 0, -1, 0, 0, 5, 0, 0, 1.5, 10));
        // passes wide
        assertFalse(ShieldRule.arrives(0, 0, 0, 1, 0, 0, 5, 4, 0, 1.5, 10));
        // standing still
        assertFalse(ShieldRule.arrives(0, 0, 0, 0, 0, 0, 5, 0, 0, 1.5, 10));
    }

    @Test
    void spearGuardOnFootChargesInsteadOfBlocking() {
        assertTrue(ShieldRule.shieldDownForCharge(true, false, false));
        assertFalse(ShieldRule.shieldDownForCharge(false, false, false));
        assertFalse(ShieldRule.shieldDownForCharge(true, true, false));
        assertFalse(ShieldRule.shieldDownForCharge(true, false, true));
    }

    @Test
    void witchKeepsTheShieldDownOnlyWithoutOtherAttackers() {
        assertTrue(ShieldRule.shieldDownVsWitch(true, false));
        // another mob attacks the guard: the normal rule decides
        assertFalse(ShieldRule.shieldDownVsWitch(true, true));
        assertFalse(ShieldRule.shieldDownVsWitch(false, false));
    }

    @Test
    void ravagerIsNoChargeSpecialCaseAnyMore() {
        // Only creepers keep the spear guard's shield up; a ravager is handled by RavagerRules (block, then strike).
        assertTrue(ShieldRule.shieldDownForCharge(true, false, false));
    }

    @Test
    void shieldGuardBlocksTheBiteThenStrikes() {
        // Ravager ready to bite in reach: shield up, no strike. After the blocked bite: strike. Stunned: strike, shield down.
        assertTrue(RavagerRules.shieldUp(RavagerRules.Phase.IDLE, 2.5));
        assertFalse(RavagerRules.strikeNow(RavagerRules.Phase.IDLE, false));
        assertTrue(RavagerRules.strikeNow(RavagerRules.Phase.WINDUP, true));
        assertFalse(RavagerRules.shieldUp(RavagerRules.Phase.STUNNED, 2.5));
        assertTrue(RavagerRules.strikeNow(RavagerRules.Phase.STUNNED, false));
    }
}
