package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.MountedFollowRules.Step.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MountedFollowRulesTest {
    @Test
    void startsAboveTheStartDistance() {
        assertEquals(IDLE, MountedFollowRules.step(false, 10.0, 10, 5));
        assertEquals(START, MountedFollowRules.step(false, 10.1, 10, 5));
    }

    @Test
    void stopsAtTheStopDistance() {
        assertEquals(FOLLOWING, MountedFollowRules.step(true, 5.1, 10, 5));
        assertEquals(STOP, MountedFollowRules.step(true, 5.0, 10, 5));
    }

    @Test
    void hysteresisBetweenStopAndStart() {
        assertEquals(IDLE, MountedFollowRules.step(false, 7, 10, 5));
        assertEquals(FOLLOWING, MountedFollowRules.step(true, 7, 10, 5));
    }

    @Test
    void catchUpOnlyAboveItsDistance() {
        assertEquals(MountedFollowRules.FOLLOW_SPEED, MountedFollowRules.speed(20.0, 20, 5), 1e-9);
        assertEquals(MountedFollowRules.CATCH_UP_SPEED, MountedFollowRules.speed(20.1, 20, 5), 1e-9);
        assertEquals(MountedFollowRules.FOLLOW_SPEED, MountedFollowRules.speed(12, 20, 5), 1e-9);
    }

    @Test
    void slowsDownCloseToTheStopDistance() {
        assertEquals(MountedFollowRules.SLOW_SPEED, MountedFollowRules.speed(5 + MountedFollowRules.SLOW_ZONE, 20, 5), 1e-9);
        assertEquals(MountedFollowRules.FOLLOW_SPEED, MountedFollowRules.speed(5 + MountedFollowRules.SLOW_ZONE + 0.1, 20, 5), 1e-9);
        assertTrue(MountedFollowRules.SLOW_SPEED < MountedFollowRules.FOLLOW_SPEED && MountedFollowRules.FOLLOW_SPEED <= MountedFollowRules.CATCH_UP_SPEED);
    }

    @Test
    void configDistancesAreOrdered() {
        assertEquals(5, MountedFollowRules.stopDistance(10, 5), 1e-9);
        assertEquals(9, MountedFollowRules.stopDistance(10, 10), 1e-9, "stop at the start distance: pulled below it");
        assertEquals(9, MountedFollowRules.stopDistance(10, 30), 1e-9);
        assertEquals(32, MountedFollowRules.teleportDistance(10, 32), 1e-9);
        assertEquals(8, MountedFollowRules.teleportDistance(5, 3), 1e-9, "never below 8");
        assertEquals(20, MountedFollowRules.teleportDistance(20, 12), 1e-9, "never below the start distance");
    }

    @Test
    void teleportOnlyAboveItsDistance() {
        assertFalse(MountedFollowRules.shouldTeleport(32.0, 32, true, false, false, true));
        assertTrue(MountedFollowRules.shouldTeleport(32.1, 32, true, false, false, true));
    }

    @Test
    void noSpotNoTeleport() {
        assertTrue(MountedFollowRules.wantsTeleport(50, 32, true, false, false));
        assertFalse(MountedFollowRules.shouldTeleport(50, 32, true, false, false, false));
    }

    @Test
    void sameConditionsAsTheBaseTeleport() {
        assertFalse(MountedFollowRules.shouldTeleport(50, 32, false, false, false, true), "other dimension");
        assertFalse(MountedFollowRules.shouldTeleport(50, 32, true, true, false, true), "leader flying");
        assertFalse(MountedFollowRules.shouldTeleport(50, 32, true, false, true, true), "in a fight");
    }

    @Test
    void ringsGrowOutwardAndSkipTheCentre() {
        var offsets = MountedFollowRules.ringOffsets(3, 5);
        assertEquals(24 + 32 + 40, offsets.size());
        assertTrue(offsets.stream().allMatch(o -> Math.max(Math.abs(o[0]), Math.abs(o[1])) >= 3));
        assertEquals(3, Math.max(Math.abs(offsets.getFirst()[0]), Math.abs(offsets.getFirst()[1])));
        assertEquals(5, Math.max(Math.abs(offsets.getLast()[0]), Math.abs(offsets.getLast()[1])));
    }
}
