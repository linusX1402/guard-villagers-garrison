package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.CasterFocusRules.Assign;
import io.github.linusx1402.garrison.rules.CasterFocusRules.CasterC;
import io.github.linusx1402.garrison.rules.CasterFocusRules.GuardC;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CasterFocusRulesTest {
    private static GuardC g(int id, boolean ranged, double dist) { return new GuardC(id, ranged, true, Map.of(100, dist), null); }

    private static List<GuardC> group(int n, int rangedCount) {
        List<GuardC> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(g(i, i < rangedCount, 5 + i));
        return l;
    }

    private static final List<CasterC> ONE = List.of(new CasterC(100, 1));

    @Test void slotsAndMax() {
        assertEquals(0, CasterFocusRules.slotsPerCaster(1));
        assertEquals(1, CasterFocusRules.slotsPerCaster(2));
        assertEquals(1, CasterFocusRules.slotsPerCaster(5));
        assertEquals(2, CasterFocusRules.slotsPerCaster(6));
        assertEquals(0, CasterFocusRules.maxFocusers(1));
        assertEquals(1, CasterFocusRules.maxFocusers(2));
        assertEquals(2, CasterFocusRules.maxFocusers(5));
        assertEquals(3, CasterFocusRules.maxFocusers(6));
    }

    @Test void loneGuardGetsNoRule() {
        assertFalse(CasterFocusRules.mayClaim(true, 5, 20, true, true, false, 1));
        assertTrue(CasterFocusRules.assign(ONE, group(1, 1)).isEmpty());
    }

    @Test void rangedNeedsReachAndSight() {
        assertTrue(CasterFocusRules.mayClaim(true, 20, 20, true, false, true, 4));
        assertFalse(CasterFocusRules.mayClaim(true, 20.1, 20, true, true, false, 4));
        assertFalse(CasterFocusRules.mayClaim(true, 5, 20, false, true, false, 4));
    }

    @Test void meleeOnlyWithin8InZoneAndNotHit() {
        assertTrue(CasterFocusRules.mayClaim(false, 8, 0, true, true, false, 4));
        assertFalse(CasterFocusRules.mayClaim(false, 8.1, 0, true, true, false, 4));
        assertFalse(CasterFocusRules.mayClaim(false, 5, 0, true, false, false, 4));
        assertFalse(CasterFocusRules.mayClaim(false, 5, 0, true, true, true, 4));
    }

    @Test void fiveGuardsOneSlotTwoFocusersMax() {
        List<CasterC> two = List.of(new CasterC(100, 2), new CasterC(101, 1));
        List<GuardC> gs = new ArrayList<>();
        for (int i = 0; i < 5; i++) gs.add(new GuardC(i, true, true, Map.of(100, 5.0 + i, 101, 5.0 + i), null));
        List<Assign> a = CasterFocusRules.assign(two, gs);
        assertEquals(2, a.size());
        assertEquals(1, a.stream().filter(x -> x.casterId() == 100).count());
        assertEquals(1, a.stream().filter(x -> x.casterId() == 101).count());
    }

    @Test void sixGuardsTwoSlotsOnOneCaster() {
        List<Assign> a = CasterFocusRules.assign(ONE, group(6, 6));
        assertEquals(2, a.size());
        assertTrue(a.stream().allMatch(x -> x.casterId() == 100));
    }

    @Test void fourGuardsOneOnTheWitch() {
        assertEquals(1, CasterFocusRules.assign(ONE, group(4, 4)).size());
    }

    @Test void rangedBeforeMeleeEvenWhenFarther() {
        List<GuardC> gs = List.of(g(1, false, 2), g(2, true, 15), g(3, false, 3), g(4, false, 4));
        List<Assign> a = CasterFocusRules.assign(ONE, gs);
        assertEquals(List.of(new Assign(2, 100)), a); // 4 guards: one slot
    }

    @Test void ineligibleGuardsAreSkipped() {
        List<GuardC> gs = List.of(new GuardC(1, true, false, Map.of(100, 1.0), null), g(2, false, 7), g(3, false, 8));
        List<Assign> a = CasterFocusRules.assign(ONE, gs);
        assertEquals(List.of(new Assign(2, 100)), a);
    }

    @Test void bestCasterFirstWhenFewGuards() {
        List<CasterC> cs = List.of(new CasterC(100, 1), new CasterC(101, 5));
        List<GuardC> gs = List.of(new GuardC(1, true, true, Map.of(100, 3.0, 101, 9.0), null), g(2, true, 4), g(3, true, 5), g(4, true, 6));
        List<Assign> a = CasterFocusRules.assign(cs, gs);
        assertEquals(2, a.size());
        assertEquals(101, a.get(0).casterId());
    }

    @Test void existingClaimIsKept() {
        List<GuardC> gs = List.of(g(1, true, 2), new GuardC(2, false, true, Map.of(100, 9.0), 100), g(3, true, 3), g(4, true, 4));
        List<Assign> a = CasterFocusRules.assign(ONE, gs);
        assertEquals(List.of(new Assign(2, 100)), a);
        assertEquals(a, CasterFocusRules.assign(ONE, gs));
    }

    @Test void claimOnGoneCasterIsDropped() {
        List<GuardC> gs = List.of(new GuardC(1, true, true, Map.of(100, 5.0), 77), g(2, true, 6));
        assertEquals(List.of(new Assign(1, 100)), CasterFocusRules.assign(ONE, gs));
    }

    @Test void pauseOnCloseHitter() {
        assertTrue(CasterFocusRules.shouldPause(3, 40, false));
        assertFalse(CasterFocusRules.shouldPause(3.1, 10, false));
        assertFalse(CasterFocusRules.shouldPause(2, 41, false));
    }

    @Test void vexHitsNeverPause() {
        assertFalse(CasterFocusRules.shouldPause(1, 0, true));
    }
}
