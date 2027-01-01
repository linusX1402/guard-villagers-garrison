package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.TargetRules.Cand;
import java.util.List;
import org.junit.jupiter.api.Test;

class TargetRulesTest {
    private static final int NEVER = 100000;

    private static Cand c(int id, double dist, int hit) { return new Cand(id, dist, true, hit); }
    private static Cand danger(int id, double dist, boolean low) { return new Cand(id, dist, true, NEVER, low, true); }

    @Test void nearerScoresHigher() {
        assertTrue(TargetRules.score(c(1, 5, NEVER)) > TargetRules.score(c(2, 9, NEVER)));
    }

    @Test void hitBonusFallsOffWithAge() {
        assertEquals(-10 + 20, TargetRules.score(c(1, 10, 60)));
        assertEquals(-10 + 10, TargetRules.score(c(1, 10, 61)));
        assertEquals(-10 + 10, TargetRules.score(c(1, 10, 100)));
        assertEquals(-10, TargetRules.score(c(1, 10, 101)));
    }

    @Test void bestSkipsInvisibleAndBreaksTiesBySmallerId() {
        assertNull(TargetRules.best(List.of()));
        assertNull(TargetRules.best(List.of(new Cand(1, 2, false, NEVER))));
        assertEquals(2, TargetRules.best(List.of(c(5, 6, NEVER), c(2, 6, NEVER))).id());
        assertEquals(3, TargetRules.best(List.of(new Cand(1, 1, false, 0), c(3, 9, NEVER))).id());
    }

    @Test void rangedHoldsForMinTime() {
        Cand cur = c(1, 20, NEVER), best = c(2, 5, 0);
        assertFalse(TargetRules.shouldSwitchRanged(39, cur, best));
        assertTrue(TargetRules.shouldSwitchRanged(40, cur, best));
    }

    @Test void rangedNeedsMargin() {
        Cand cur = c(1, 10, NEVER);
        assertFalse(TargetRules.shouldSwitchRanged(100, cur, c(2, 2, NEVER)));   // exactly 8 better
        assertTrue(TargetRules.shouldSwitchRanged(100, cur, c(2, 1.9, NEVER)));
        assertFalse(TargetRules.shouldSwitchRanged(100, cur, cur));
        assertFalse(TargetRules.shouldSwitchRanged(100, cur, null));
    }

    @Test void rangedSwitchesAtOnceOffGoneOrInvisibleTarget() {
        assertTrue(TargetRules.shouldSwitchRanged(0, null, c(2, 30, NEVER)));
        assertTrue(TargetRules.shouldSwitchRanged(0, new Cand(1, 5, false, NEVER), c(2, 30, NEVER)));
    }

    @Test void meleeStaysWhileTargetInReach() {
        Cand cur = c(1, 3, NEVER), hitter = c(2, 3, 5);
        assertFalse(TargetRules.shouldSwitchMelee(100, cur, hitter, 3));
    }

    @Test void meleeSwitchesOnlyWhenOutOfReachAndOtherHitsAndIsClose() {
        Cand cur = c(1, 6, NEVER);
        assertTrue(TargetRules.shouldSwitchMelee(40, cur, c(2, 4, 30), 3));
        assertFalse(TargetRules.shouldSwitchMelee(39, cur, c(2, 4, 30), 3));      // hold
        assertFalse(TargetRules.shouldSwitchMelee(40, cur, c(2, 4, 61), 3));      // did not hit recently
        assertFalse(TargetRules.shouldSwitchMelee(40, cur, c(2, 5.1, 30), 3));    // beyond reach + 2
        assertFalse(TargetRules.shouldSwitchMelee(40, c(1, 5, NEVER), c(2, 4, 30), 3)); // cur at reach + 2: still in reach
    }

    @Test void meleeLeavesUnseenTarget() {
        assertTrue(TargetRules.shouldSwitchMelee(40, new Cand(1, 2, false, NEVER), c(2, 4, 30), 3));
    }

    @Test void vexIsDroppedWhenAnotherDangerExists() {
        Cand vex = new Cand(1, 2, true, 0, true, true), pillager = danger(2, 15, false);
        assertEquals(2, TargetRules.best(List.of(vex, pillager)).id());
    }

    @Test void vexIsFoughtWhenNothingElseIsADanger() {
        Cand vex = danger(1, 4, true), far = new Cand(2, 20, true, NEVER, false, false);
        assertEquals(1, TargetRules.best(List.of(vex, far)).id());
        assertEquals(1, TargetRules.best(List.of(vex)).id());
    }

    @Test void guardOnVexSwitchesAtOnceRangedAndMelee() {
        Cand vex = new Cand(1, 2, true, 0, true, true), pillager = danger(2, 5, false);
        assertTrue(TargetRules.shouldSwitchRanged(0, vex, pillager));
        assertTrue(TargetRules.shouldSwitchMelee(0, vex, pillager, 3));
        assertFalse(TargetRules.shouldSwitchMelee(0, vex, danger(2, 6, false), 3)); // not within reach
        assertFalse(TargetRules.shouldSwitchRanged(0, vex, new Cand(2, 5, true, NEVER, false, false)));
    }

    @Test void guardOnPillagerDoesNotSwitchToVex() {
        Cand pillager = danger(1, 4, false), vex = new Cand(2, 2, true, 0, true, true);
        assertFalse(TargetRules.shouldSwitchMelee(100, pillager, vex, 3));
        assertFalse(TargetRules.shouldSwitchRanged(100, pillager, vex));
    }

    @Test
    void aHitterInReachIsFoughtWhileTheTargetIsNot() {
        TargetRules.Cand hitter = new TargetRules.Cand(2, 1.3, true, 5);
        assertTrue(TargetRules.fightsHitterInReach(false, false, true, hitter));
        assertFalse(TargetRules.fightsHitterInReach(true, false, true, hitter), "the target is in reach");
        assertFalse(TargetRules.fightsHitterInReach(false, false, false, hitter), "the hitter is not in reach");
        assertFalse(TargetRules.fightsHitterInReach(false, false, true, new TargetRules.Cand(2, 1.3, true, TargetRules.HIT_WINDOW + 1)), "an old hit");
        TargetRules.Cand vex = new TargetRules.Cand(3, 1.3, true, 5, true, true);
        assertFalse(TargetRules.fightsHitterInReach(false, false, true, vex), "a vex does not draw the guard off its summoner");
        assertTrue(TargetRules.fightsHitterInReach(false, true, true, vex));
    }
}
