package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.RetreatRules.Candidate;
import io.github.linusx1402.garrison.rules.RetreatRules.End;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetreatRulesTest {
    private static boolean start(float hp, boolean fight, boolean blocked, long now, long noStart, boolean enabled) {
        return RetreatRules.shouldStart(enabled, hp, 20, 30, fight, blocked, now, noStart);
    }

    @Test
    void startsOnlyBelowTheLimitInAFight() {
        assertTrue(start(5, true, false, 100, 0, true));
        assertFalse(start(6, true, false, 100, 0, true), "30% of 20 is 6: the limit itself does not start");
        assertFalse(start(5, false, false, 100, 0, true), "hurt outside a fight");
        assertFalse(start(5, true, true, 100, 0, true), "post, screen, follow, mount");
        assertFalse(start(5, true, false, 100, 0, false), "disabled");
        assertFalse(start(5, true, false, 100, 101, true), "gave up lately");
        assertTrue(start(5, true, false, 101, 101, true));
    }

    @Test
    void returnIsAlwaysAboveStart() {
        assertEquals(70, RetreatRules.effectiveReturn(30, 70));
        assertEquals(31, RetreatRules.effectiveReturn(30, 10));
        assertEquals(31, RetreatRules.effectiveReturn(30, 30));
        assertEquals(91, RetreatRules.effectiveReturn(90, 50));
        assertEquals(100, RetreatRules.effectiveReturn(100, 100));
    }

    @Test
    void hysteresisKeepsRetreatingBetweenTheLimits() {
        // 50% is above the start limit but below the return limit: no end yet.
        assertEquals(End.NONE, RetreatRules.end(10, 20, 30, 70, 100, -1, 50, 90, 30));
        assertEquals(End.HEALED, RetreatRules.end(14, 20, 30, 70, 100, -1, 50, 90, 30));
    }

    @Test
    void givesUpAfterTheTimeoutInDanger() {
        assertEquals(End.NONE, RetreatRules.end(2, 20, 30, 70, 600, 1, -1, 0, 30));
        assertEquals(End.GAVE_UP, RetreatRules.end(2, 20, 30, 70, 601, 1, -1, 0, 30));
        assertEquals(End.NONE, RetreatRules.end(2, 20, 30, 70, 100_000, -1, -1, 0, 30), "neither timer runs");
    }

    @Test
    void stallsWhenSafeAndNotHealing() {
        assertEquals(End.NONE, RetreatRules.end(2, 20, 30, 70, 1000, -1, 0, 0, 30));
        assertEquals(End.STALLED, RetreatRules.end(2, 20, 30, 70, 1200, -1, 0, 0, 30));
        assertEquals(End.NONE, RetreatRules.end(2, 20, 30, 70, 1200, -1, 0, 100, 30), "health rose at 100");
        assertEquals(End.NONE, RetreatRules.end(2, 20, 30, 70, 1300, -1, 200, 0, 30), "safe only since 200");
    }

    @Test
    void safeNeedsNoRecentHitAndNoThreatNear() {
        assertTrue(RetreatRules.safe(false, -1));
        assertTrue(RetreatRules.safe(false, 16.5));
        assertFalse(RetreatRules.safe(false, 16));
        assertFalse(RetreatRules.safe(true, 40));
        assertTrue(RetreatRules.hurtRecently(150, 100, true));
        assertFalse(RetreatRules.hurtRecently(200, 100, true));
        assertFalse(RetreatRules.hurtRecently(110, 100, false));
    }

    @Test
    void refugesRankByGroupThenDistance() {
        double none = Double.POSITIVE_INFINITY;
        List<Candidate> c = List.of(new Candidate(RetreatRules.GUARD, 5, none), new Candidate(RetreatRules.BELL, 10, none),
                new Candidate(RetreatRules.CLERIC, 30, none), new Candidate(RetreatRules.CLERIC, 20, none));
        assertEquals(List.of(3, 2, 1, 0), RetreatRules.rank(c, 48));
    }

    @Test
    void refugesAreSkippedWhenTooFarOrBehindTheEnemy() {
        List<Candidate> c = List.of(new Candidate(RetreatRules.CLERIC, 10, 4), new Candidate(RetreatRules.BELL, 60, 100),
                new Candidate(RetreatRules.GUARD, 12, 12));
        assertEquals(List.of(2), RetreatRules.rank(c, 48), "cleric behind the enemy, bell too far; equal distance is fine");
        assertEquals(List.of(), RetreatRules.rank(List.of(), 48));
    }

    @Test
    void aRefugeWithTheEnemyAtItIsNoRefuge() {
        assertFalse(RetreatRules.usable(new Candidate(RetreatRules.BELL, 4, 11), 48), "arrived 4 blocks from the bell, the enemy may be 7 from the guard");
        assertTrue(RetreatRules.usable(new Candidate(RetreatRules.BELL, 4, 12), 48));
    }

    @Test
    void onlyAnEnemyInBetweenCutsOffARefuge() {
        assertTrue(RetreatRules.cutOff(new Candidate(RetreatRules.BELL, 10, 5)));
        assertFalse(RetreatRules.cutOff(new Candidate(RetreatRules.BELL, 5, 7)), "the enemy at its heels");
    }

    @Test
    void aSafeFollowerCatchesUpWithoutFlicker() {
        assertFalse(RetreatRules.followsLeader(false, 40, false), "not while in danger");
        assertFalse(RetreatRules.followsLeader(true, 9, false));
        assertTrue(RetreatRules.followsLeader(true, 11, false));
        assertTrue(RetreatRules.followsLeader(true, 9, true));
        assertFalse(RetreatRules.followsLeader(true, 6, true));
    }

    @Test
    void atMostFourRefugesAreTried() {
        List<Candidate> c = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) c.add(new Candidate(RetreatRules.GUARD, 10 + i, 100));
        assertEquals(List.of(0, 1, 2, 3), RetreatRules.rank(c, 48));
    }

    @Test
    void movingRefugesAndArrival() {
        assertFalse(RetreatRules.refugeMoved(4));
        assertTrue(RetreatRules.refugeMoved(4.1));
        assertTrue(RetreatRules.arrived(4));
        assertFalse(RetreatRules.arrived(4.5));
        assertTrue(RetreatRules.threatBreaksRest(true, 7.9));
        assertFalse(RetreatRules.threatBreaksRest(true, 8));
        assertFalse(RetreatRules.threatBreaksRest(false, 2));
        assertFalse(RetreatRules.threatBreaksRest(true, -1));
    }

    @Test
    void corneredNeedsReachAndThreeFailures() {
        assertTrue(RetreatRules.cornered(3, 3));
        assertFalse(RetreatRules.cornered(3.1, 3));
        assertFalse(RetreatRules.cornered(2, 2));
        assertFalse(RetreatRules.cornered(-1, 5));
        assertTrue(RetreatRules.corneredOver(false, -1, 0));
        assertFalse(RetreatRules.corneredOver(true, -1, 100));
        assertFalse(RetreatRules.corneredOver(true, 100, 139));
        assertTrue(RetreatRules.corneredOver(true, 100, 140));
    }

    private static final double INF = Double.POSITIVE_INFINITY;

    private static RetreatRules.Point p(double x, double z) {
        return new RetreatRules.Point(x, 0, z);
    }

    @Test
    void whileFleeingHelpersComeBeforeClericAndBell() {
        List<Candidate> c = List.of(new Candidate(RetreatRules.CLERIC, 5, INF), new Candidate(RetreatRules.BELL, 6, INF),
                new Candidate(RetreatRules.GUARD, 30, INF));
        assertEquals(List.of(2, 0, 1), RetreatRules.rank(c, 48, RetreatRules.Phase.FLEE));
        assertEquals(List.of(0, 1, 2), RetreatRules.rank(c, 48, RetreatRules.Phase.REST), "safe: the old order");
        assertEquals(List.of(0, 1, 2), RetreatRules.rank(c, 48), "the two-argument rank is the old order");
    }

    @Test
    void aHelperNextToTheEnemyIsStillRanked() {
        // Helpers are built with an infinite threat distance: the 12-block rule and cutOff do not apply to them.
        assertEquals(List.of(0), RetreatRules.rank(List.of(new Candidate(RetreatRules.GUARD, 10, INF)), 48, RetreatRules.Phase.FLEE));
        assertFalse(RetreatRules.cutOff(new Candidate(RetreatRules.GUARD, 10, INF)));
    }

    @Test
    void helpersAreRankedByDistanceLessCompany() {
        assertEquals(20, RetreatRules.helperScore(20, 0));
        assertEquals(14, RetreatRules.helperScore(20, 2));
        assertEquals(11, RetreatRules.helperScore(20, 3));
        assertEquals(11, RetreatRules.helperScore(20, 9), "at most three count");
        List<Candidate> c = List.of(new Candidate(RetreatRules.GUARD, RetreatRules.helperScore(15, 0), INF),
                new Candidate(RetreatRules.GUARD, RetreatRules.helperScore(20, 3), INF));
        assertEquals(List.of(1, 0), RetreatRules.rank(c, 48, RetreatRules.Phase.FLEE), "a group of three 5 blocks farther wins");
    }

    @Test
    void theSpotBehindAHelperNeedsNoEnemyWithinFourBlocks() {
        assertTrue(RetreatRules.helperSpotFree(-1));
        assertTrue(RetreatRules.helperSpotFree(4.5));
        assertFalse(RetreatRules.helperSpotFree(4));
        assertFalse(RetreatRules.helperSpotFree(1));
    }

    @Test
    void aPathThroughAnEnemyIsBlocked() {
        List<RetreatRules.Point> path = List.of(p(2, 0), p(6, 0), p(10, 0));
        assertTrue(RetreatRules.pathBlocked(path, List.of(p(8, 1)), p(0, 0)), "the node at 10 is 2.2 from the enemy at 8");
        assertFalse(RetreatRules.pathBlocked(path, List.of(p(6, 6)), p(0, 0)), "6 blocks beside the path");
        assertTrue(RetreatRules.pathBlocked(path, List.of(p(6, 4)), p(0, 0)), "4 blocks counts");
        assertFalse(RetreatRules.pathBlocked(path, List.of(), p(0, 0)));
    }

    @Test
    void aGuardNextToAnEnemyMayLeaveButNotWalkCloser() {
        List<RetreatRules.Point> away = List.of(p(-2, 0), p(-5, 0), p(-9, 0));
        assertFalse(RetreatRules.pathBlocked(away, List.of(p(1, 0)), p(0, 0)), "all nodes farther from the enemy than the guard");
        List<RetreatRules.Point> past = List.of(p(1, 1), p(3, 1));
        assertTrue(RetreatRules.pathBlocked(past, List.of(p(2, 0)), p(0, 0)), "a way past the enemy is not");
        assertFalse(RetreatRules.pathBlocked(List.of(p(0, 3)), List.of(p(0, 1)), p(0, 0.5)), "not closer than now");
    }

    @Test
    void enemiesFarAboveOrBelowAreIgnored() {
        List<RetreatRules.Point> path = List.of(p(5, 0));
        assertFalse(RetreatRules.pathBlocked(path, List.of(new RetreatRules.Point(5, 4.5, 1)), p(0, 0)));
        assertTrue(RetreatRules.pathBlocked(path, List.of(new RetreatRules.Point(5, 4, 1)), p(0, 0)));
        assertFalse(RetreatRules.pathBlocked(path, List.of(new RetreatRules.Point(5, -5, 1)), p(0, 0)));
    }

    @Test
    void atAHelperTheGuardPlansAgainOnlyWhenNeededAndNotTooOften() {
        assertFalse(RetreatRules.helperReplan(false, 2, 9, 100, false), "nothing changed");
        assertTrue(RetreatRules.helperReplan(false, 4.1, -1, 100, false), "the helper moved more than 4 blocks");
        assertFalse(RetreatRules.helperReplan(false, 4, -1, 100, false), "4 blocks is not more");
        assertTrue(RetreatRules.helperReplan(false, 0, 4.9, 20, false), "an enemy within 5 blocks");
        assertFalse(RetreatRules.helperReplan(false, 0, 4.9, 19, false), "at least 20 ticks between plans");
        assertTrue(RetreatRules.helperReplan(true, 0, -1, 0, true), "hurried: at once");
    }

    @Test
    void huntedNeedsAnEnemyInRadius() {
        assertTrue(RetreatRules.hunted(10, 16));
        assertTrue(RetreatRules.hunted(16, 16));
        assertFalse(RetreatRules.hunted(17, 16));
        assertFalse(RetreatRules.hunted(-1, 16));
        assertFalse(RetreatRules.hunted(10, RetreatRules.HUNTED_FOLLOWER_RADIUS));
    }

    @Test
    void huntedLastsTenTicksAfterTheEnemyLeft() {
        long until = RetreatRules.huntedUntil(100, 5, 16, 0);
        assertEquals(110, until);
        assertEquals(110, RetreatRules.huntedUntil(110, -1, 16, until)); // no enemy: unchanged
        assertTrue(RetreatRules.stillHunted(109, until));
        assertFalse(RetreatRules.stillHunted(110, until));
    }

    @Test
    void anyCloseHostileMobWithSightHuntsWhoeverItTargets() {
        assertTrue(RetreatRules.closeHunter(6, true, false, false, true, false));   // zombie that looks elsewhere
        assertFalse(RetreatRules.closeHunter(6, false, false, false, true, false)); // no sight
        assertFalse(RetreatRules.closeHunter(9, true, false, false, true, false));  // too far
        assertFalse(RetreatRules.closeHunter(6, true, false, false, false, false)); // not hostile
        assertFalse(RetreatRules.closeHunter(6, true, false, false, true, true));   // a friend holds it
    }

    @Test
    void aMobThatTargetsTheGuardHuntsItWithinSixteenAndShootersWithSightFartherOut() {
        assertTrue(RetreatRules.closeHunter(15, false, true, false, true, false));
        assertFalse(RetreatRules.closeHunter(20, true, true, false, true, false));
        assertTrue(RetreatRules.closeHunter(20, true, true, true, true, false));
        assertFalse(RetreatRules.closeHunter(20, false, true, true, true, false));
        assertFalse(RetreatRules.closeHunter(25, true, true, true, true, false));
    }

    @Test
    void giveUpTimerOnlyStandsStillForARunningHuntedGuard() {
        assertTrue(RetreatRules.holdsGiveUp(true, RetreatRules.Phase.FLEE));
        assertFalse(RetreatRules.holdsGiveUp(false, RetreatRules.Phase.FLEE));
        assertFalse(RetreatRules.holdsGiveUp(true, RetreatRules.Phase.CORNERED));
    }

    @Test
    void awayScoreRanksInsideTheLeashFirst() {
        double inside = RetreatRules.awayScore(-1, false, -1, 4);
        double far = RetreatRules.awayScore(5, true, 1, 40);
        assertTrue(inside > far, "a bad spot inside beats a great one outside");
        assertTrue(RetreatRules.awayScore(2, false, -1, 10) > RetreatRules.awayScore(9, false, -1, 10), "less outside is better");
    }

    @Test
    void awayScorePrefersOwnLandFriendsAndDistance() {
        double base = RetreatRules.awayScore(-5, false, -1, 10);
        assertTrue(RetreatRules.awayScore(-5, true, -1, 10) > base);
        assertTrue(RetreatRules.awayScore(-5, false, 4, 10) > base);
        assertTrue(RetreatRules.awayScore(-5, false, 4, 10) > RetreatRules.awayScore(-5, false, 20, 10));
        assertTrue(RetreatRules.awayScore(-5, false, -1, 20) > base);
        assertEquals(RetreatRules.awayScore(-5, false, -1, 32), RetreatRules.awayScore(-5, false, -1, 90), "far enough is far enough");
    }

    @Test
    void leashExcessAndNearLimit() {
        assertEquals(-12, RetreatRules.leashExcess(20, 32));
        assertTrue(RetreatRules.nearLimit(-8));
        assertTrue(RetreatRules.nearLimit(10));
        assertFalse(RetreatRules.nearLimit(-9));
    }

    @Test
    void refugesInsideTheLeashComeBeforeBetterOnesOutside() {
        var cleric = new RetreatRules.Candidate(RetreatRules.CLERIC, 10, 40, true);
        var guardInside = new RetreatRules.Candidate(RetreatRules.GUARD, 20, 40, false);
        var order = RetreatRules.rank(java.util.List.of(cleric, guardInside), 48, RetreatRules.Phase.FLEE);
        assertEquals(java.util.List.of(1, 0), order);
        assertEquals(java.util.List.of(0), RetreatRules.rank(java.util.List.of(cleric), 48, RetreatRules.Phase.FLEE), "an outside one is still used when it is all there is");
    }
}
