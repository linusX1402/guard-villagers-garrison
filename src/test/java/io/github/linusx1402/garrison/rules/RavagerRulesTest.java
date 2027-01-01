package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.RavagerRules.Phase;
import org.junit.jupiter.api.Test;

class RavagerRulesTest {
    @Test
    void phasesFromTheCounters() {
        assertEquals(Phase.IDLE, RavagerRules.phase(0, 0, 0));
        assertEquals(Phase.WINDUP, RavagerRules.phase(10, 0, 0));
        assertEquals(Phase.STUNNED, RavagerRules.phase(0, 40, 0));
        assertEquals(Phase.STUNNED, RavagerRules.phase(7, 1, 0)); // stunned wins over a bite in progress
        assertEquals(Phase.ROAR_PENDING, RavagerRules.phase(0, 0, 20));
        assertEquals(Phase.ROAR_PENDING, RavagerRules.phase(0, 0, 11));
        assertEquals(Phase.RECOVER, RavagerRules.phase(0, 0, 10)); // the roar fires as the counter reaches 10
        assertEquals(Phase.RECOVER, RavagerRules.phase(0, 0, 1));
    }

    @Test
    void roarComesFiftyTicksAfterTheStun() {
        assertEquals(RavagerRules.STUN_TO_ROAR_TICKS, RavagerRules.ticksToRoar(0, 40, 0));
        assertEquals(11, RavagerRules.ticksToRoar(0, 1, 0));
        assertEquals(10, RavagerRules.ticksToRoar(0, 0, 20));
        assertEquals(1, RavagerRules.ticksToRoar(0, 0, 11));
        assertEquals(0, RavagerRules.ticksToRoar(0, 0, 10));
        assertEquals(Integer.MAX_VALUE, RavagerRules.ticksToRoar(0, 0, 0));
        assertEquals(Integer.MAX_VALUE, RavagerRules.ticksToRoar(10, 0, 0));
    }

    @Test
    void gapIsPerAxisOutsideTheBoxes() {
        assertEquals(0, RavagerRules.gap(1, 1, 0.975, 0.3));
        assertEquals(3 - 1.275, RavagerRules.gap(3, 1, 0.975, 0.3), 1e-9);
        assertEquals(3 - 1.275, RavagerRules.gap(1, -3, 0.975, 0.3), 1e-9);
        assertEquals(5 - 1.275, RavagerRules.gap(5, 5, 0.975, 0.3), 1e-9);
    }

    @Test
    void safeGapIsAboutSevenBlocks() {
        assertEquals(7.0, RavagerRules.safeGap(), 1e-9);
    }

    @Test
    void staysAndStrikesWhileThereIsTime() {
        // 7 blocks to cover at 0.2 per tick = 35 ticks, plus the lead: a guard at the ravager leaves at once, a fast one later.
        double travel = RavagerRules.travelTicks(0, 0.2);
        assertEquals(35, travel, 1e-9);
        assertFalse(RavagerRules.mustLeave(Phase.STUNNED, 50, 0, travel));
        double fast = RavagerRules.travelTicks(5, 0.3);
        assertFalse(RavagerRules.mustLeave(Phase.STUNNED, 40, 5, fast));
    }

    @Test
    void leavesWhenTimeIsJustEnough() {
        double travel = RavagerRules.travelTicks(0, 0.2);
        assertTrue(RavagerRules.mustLeave(Phase.STUNNED, 45, 0, travel)); // 35 + lead 10
        assertTrue(RavagerRules.mustLeave(Phase.ROAR_PENDING, 9, 2, RavagerRules.travelTicks(2, 0.2)));
    }

    @Test
    void everyoneInTheZoneLeavesWithThirtyTicksLeft() {
        double travel = RavagerRules.travelTicks(5, 0.3);
        assertTrue(RavagerRules.travelTicks(5, 0.3) + RavagerRules.LEAD_TICKS < RavagerRules.DEPART_TICKS);
        assertFalse(RavagerRules.mustLeave(Phase.STUNNED, 31, 5, travel));
        assertTrue(RavagerRules.mustLeave(Phase.STUNNED, 30, 5, travel));
    }

    @Test
    void closerGuardsLeaveLater() {
        assertTrue(RavagerRules.travelTicks(4, 0.2) < RavagerRules.travelTicks(0, 0.2));
        assertFalse(RavagerRules.mustLeave(Phase.STUNNED, 35, 4, RavagerRules.travelTicks(4, 0.2)));
        assertTrue(RavagerRules.mustLeave(Phase.STUNNED, 30, 4, RavagerRules.travelTicks(4, 0.2)));
    }

    @Test
    void chasersHoldBackFromTheLastThirtyTicks() {
        assertFalse(RavagerRules.holdsBack(Phase.STUNNED, 31));
        assertTrue(RavagerRules.holdsBack(Phase.STUNNED, 30));
        assertTrue(RavagerRules.holdsBack(Phase.ROAR_PENDING, 3));
        assertFalse(RavagerRules.holdsBack(Phase.RECOVER, 0));
        assertFalse(RavagerRules.holdsBack(Phase.IDLE, Integer.MAX_VALUE));
    }

    @Test
    void guardsOutsideTheSafeGapNeverLeave() {
        assertFalse(RavagerRules.mustLeave(Phase.ROAR_PENDING, 1, RavagerRules.safeGap(), 0));
        assertFalse(RavagerRules.mustLeave(Phase.ROAR_PENDING, 1, 9, 0));
        assertEquals(0, RavagerRules.travelTicks(7.5, 0.2), 1e-9);
    }

    @Test
    void noRoarComingNoLeaving() {
        for (Phase p : new Phase[] {Phase.IDLE, Phase.WINDUP, Phase.RECOVER}) {
            assertFalse(RavagerRules.mustLeave(p, 0, 0, 100), p.name());
        }
    }

    @Test
    void returnOnlyOnceTheRoarIsOverOrNoneComes() {
        assertFalse(RavagerRules.mayReturn(Phase.STUNNED));
        assertFalse(RavagerRules.mayReturn(Phase.ROAR_PENDING));
        assertTrue(RavagerRules.mayReturn(Phase.RECOVER));
        assertTrue(RavagerRules.mayReturn(Phase.IDLE));
        assertTrue(RavagerRules.mayReturn(Phase.WINDUP));
    }

    @Test
    void shieldUpWhileItCanBite() {
        assertTrue(RavagerRules.shieldUp(Phase.IDLE, 3.0));
        assertFalse(RavagerRules.shieldUp(Phase.WINDUP, 2.0));
        assertFalse(RavagerRules.shieldUp(Phase.IDLE, 8.0));
        assertFalse(RavagerRules.shieldUp(Phase.STUNNED, 1.0));
        assertFalse(RavagerRules.shieldUp(Phase.ROAR_PENDING, 1.0));
        assertFalse(RavagerRules.shieldUp(Phase.RECOVER, 1.0));
    }

    @Test
    void strikeWhenItCannotFightBack() {
        for (Phase p : new Phase[] {Phase.STUNNED, Phase.RECOVER, Phase.WINDUP}) assertTrue(RavagerRules.strikeNow(p));
        assertFalse(RavagerRules.strikeNow(Phase.IDLE));
        assertFalse(RavagerRules.strikeNow(Phase.ROAR_PENDING));
    }

    @Test
    void shieldGuardWaitsForTheBiteButNotForever() {
        assertTrue(RavagerRules.waitsForBite(Phase.IDLE, true, true, 0));
        assertFalse(RavagerRules.waitsForBite(Phase.IDLE, true, true, RavagerRules.PATIENCE_TICKS));
        assertFalse(RavagerRules.waitsForBite(Phase.IDLE, false, true, 0));
        assertFalse(RavagerRules.waitsForBite(Phase.IDLE, true, false, 0));
        assertFalse(RavagerRules.waitsForBite(Phase.WINDUP, true, true, 0));
        assertFalse(RavagerRules.waitsForBite(Phase.STUNNED, true, true, 0));
    }

}
