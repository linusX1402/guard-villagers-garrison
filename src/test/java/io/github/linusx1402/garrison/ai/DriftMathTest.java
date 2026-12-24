package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class DriftMathTest {
    private static double distance(double x, double z, double tx, double tz) {
        return Math.sqrt((tx - x) * (tx - x) + (tz - z) * (tz - z));
    }

    @Test
    void averageWaypointIsCloserToTheTargetThanTheStart() {
        double x = 100, z = -40, tx = 20, tz = 30;
        double start = distance(x, z, tx, tz);
        double sumX = 0, sumZ = 0, sumDistance = 0;
        int n = 2000;
        for (int seed = 0; seed < n; seed++) {
            DriftMath.Point p = DriftMath.next(RandomSource.create(seed), x, z, tx, tz);
            sumX += p.x();
            sumZ += p.z();
            sumDistance += distance(p.x(), p.z(), tx, tz);
        }
        assertTrue(distance(sumX / n, sumZ / n, tx, tz) < start - DriftMath.MIN_STEP / 2, "mean waypoint moves toward the target");
        assertTrue(sumDistance / n < start, "on average a step gets closer");
    }

    @Test
    void waypointsSpreadAroundTheBearing() {
        double x = 0, z = 0, tx = 0, tz = 200;
        int off = 0;
        double widest = 0;
        for (int seed = 0; seed < 500; seed++) {
            DriftMath.Point p = DriftMath.next(RandomSource.create(seed), x, z, tx, tz);
            // The bearing is +z, so x is the sideways offset from the straight line.
            if (Math.abs(p.x()) > 1) off++;
            widest = Math.max(widest, Math.abs(Math.atan2(p.x(), p.z())));
        }
        assertTrue(off > 100, "many waypoints are off the straight line: " + off);
        assertTrue(widest > Math.PI / 6, "some steps are wide: " + widest);
        assertTrue(widest <= DriftMath.SPREAD + 1.0E-9, "no step is wider than the spread: " + widest);
    }

    @Test
    void neverOvershootsPastTheCentre() {
        RandomSource random = RandomSource.create(3);
        for (int i = 0; i < 5000; i++) {
            double x = random.nextInt(200) - 100, z = random.nextInt(200) - 100;
            double tx = random.nextInt(60) - 30, tz = random.nextInt(60) - 30;
            double d = distance(x, z, tx, tz);
            DriftMath.Point p = DriftMath.next(random, x, z, tx, tz);
            double step = distance(x, z, p.x(), p.z());
            assertTrue(step <= DriftMath.MAX_STEP + 1.0E-9, "step " + step);
            assertTrue(step <= d + 1.0E-9, "step " + step + " longer than the distance " + d);
            if (d > 1.0E-6) {
                // Progress along the bearing never passes the centre.
                double along = ((p.x() - x) * (tx - x) + (p.z() - z) * (tz - z)) / d;
                assertTrue(along <= d + 1.0E-9, "past the centre: " + along + " > " + d);
                assertTrue(along >= 0, "a step never points away from the centre");
            }
        }
    }

    @Test
    void atTheCentreStaysThere() {
        DriftMath.Point p = DriftMath.next(RandomSource.create(1), 5, 5, 5, 5);
        assertEquals(5, p.x());
        assertEquals(5, p.z());
    }
}
