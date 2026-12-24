package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class SpearLaneTest {
    private static final Vec3 FROM = new Vec3(0, 1.6, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final double HALF = SpearLane.WIDTH / 2;

    private static AABB box(double x, double z) {
        return new AABB(x - 0.3, 0, z - 0.3, x + 0.3, 1.8, z + 0.3);
    }

    @Test void constants() {
        assertEquals(4.5, SpearLane.REACH);
        assertEquals(1.5, SpearLane.WIDTH);
    }

    @Test void aheadInLane() {
        assertTrue(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(3, 0)));
    }

    @Test void beyondLength() {
        assertFalse(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(6, 0)));
        assertTrue(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(5, 0)));
    }

    @Test void behind() {
        assertFalse(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(-3, 0)));
    }

    @Test void sideways() {
        assertTrue(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(3, 1.0)));
        assertFalse(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(3, 2.0)));
    }

    @Test void overlappingTheStart() {
        assertTrue(SpearLane.inLane(FROM, EAST, 4.5, HALF, box(0.2, 0)));
    }

    @Test void vertical() {
        assertFalse(SpearLane.inLane(FROM, EAST, 4.5, HALF, new AABB(2, 4, -0.3, 2.6, 5.8, 0.3)));
        assertTrue(SpearLane.inLane(FROM, new Vec3(0, 1, 0), 4.5, HALF, new AABB(-0.3, 3, -0.3, 0.3, 4.8, 0.3)));
    }

    @Test void zeroLength() {
        assertFalse(SpearLane.inLane(FROM, EAST, 0, HALF, box(1, 0)));
    }

    @Test void boundsHoldTheLane() {
        AABB b = SpearLane.bounds(FROM, EAST, 4.5, HALF);
        assertTrue(b.contains(2, 1.6, 0.7));
        assertFalse(b.contains(6, 1.6, 0));
    }
}
