package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ShotAimTest {
    private static final double SPEED = 1.6;

    @Test
    void effectiveRangeKeepsTheLargerValue() {
        assertEquals(15, ShotAim.effectiveCrossbowRange(8, 15));
        assertEquals(24, ShotAim.effectiveCrossbowRange(24, 15));
    }

    @Test
    void solvedPitchHitsTheTargetHeight() {
        for (double distance : new double[]{5, 10, 15, 20}) {
            for (double dy : new double[]{-2, 0, 1.5}) {
                double pitch = ShotAim.solvePitch(distance, dy, SPEED);
                assertFalse(Double.isNaN(pitch), "solvable at " + distance + "/" + dy);
                assertEquals(dy, ShotAim.heightAt(pitch, distance, SPEED), 0.01);
            }
        }
    }

    @Test
    void farShotsAimHigherThanNearOnes() {
        double near = ShotAim.solvePitch(5, 0, SPEED);
        double far = ShotAim.solvePitch(15, 0, SPEED);
        assertTrue(far > near && near > 0);
    }

    @Test
    void unreachableTargetIsNotSolved() {
        assertFalse(ShotAim.solve(500, 0, 0, 0, 0, SPEED, 0).solved());
    }

    @Test
    void stationaryTargetAimsStraightAtItInYaw() {
        ShotAim.Aim aim = ShotAim.solve(0, 0, 13, 0, 0, SPEED, 0);
        assertTrue(aim.solved());
        assertEquals(0, aim.x(), 1.0e-9);
        assertTrue(aim.z() > 0 && aim.y() > 0);
    }

    @Test
    void movingTargetIsLedAlongItsMovement() {
        ShotAim.Aim still = ShotAim.solve(0, 0, 13, 0, 0, SPEED, 0);
        ShotAim.Aim moving = ShotAim.solve(0, 0, 13, 0.2, 0, SPEED, 0);
        assertTrue(moving.x() > still.x() + 0.01, "aims ahead of a target walking to +x");
        ShotAim.Aim away = ShotAim.solve(0, 0, 13, 0, 0.2, SPEED, 0);
        assertTrue(away.y() > still.y(), "a target walking away is farther when the shot lands");
    }

    @Test
    void leadIsCapped() {
        ShotAim.Aim wild = ShotAim.solve(0, 0, 13, 5, 0, SPEED, 0);
        double maxAngle = Math.atan2(ShotAim.MAX_LEAD, 13);
        double angle = Math.atan2(wild.x(), wild.z());
        assertTrue(angle <= maxAngle + 1.0e-6, "angle " + angle + " within " + maxAngle);
    }

    @Test
    void yawOffsetRotatesTheShot() {
        ShotAim.Aim base = ShotAim.solve(0, 0, 13, 0, 0, SPEED, 0);
        ShotAim.Aim spread = ShotAim.solve(0, 0, 13, 0, 0, SPEED, Math.toRadians(10));
        assertEquals(base.y(), spread.y(), 1.0e-9);
        assertEquals(Math.toRadians(10), Math.atan2(spread.z(), spread.x()) - Math.atan2(base.z(), base.x()), 1.0e-6);
    }
}
