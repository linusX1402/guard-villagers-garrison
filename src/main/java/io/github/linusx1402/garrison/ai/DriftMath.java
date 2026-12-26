package io.github.linusx1402.garrison.ai;

import net.minecraft.util.RandomSource;

/**
 * The next waypoint of a stray drifting toward a village (Phase 3 "Personal guards and strays"): a step of random
 * length in a random direction spread around the bearing to the village centre, so the guard wanders loosely toward it
 * instead of walking a straight line. Pure math on x/z, no world access, so it can be unit tested; the caller finds the
 * ground and checks that the chunk is loaded.
 */
public final class DriftMath {
    /** Shortest step in blocks. */
    public static final double MIN_STEP = 8;
    /** Longest step in blocks; a path search reaches about 20 blocks (the guard's follow range). */
    public static final double MAX_STEP = 16;
    /** Largest angle in radians between a step and the bearing to the centre (60 degrees either side). */
    public static final double SPREAD = Math.PI / 3;

    private DriftMath() {}

    public record Point(double x, double z) {}

    /** The next waypoint with the default step and spread. */
    public static Point next(RandomSource random, double x, double z, double targetX, double targetZ) {
        return next(random, x, z, targetX, targetZ, MIN_STEP, MAX_STEP, SPREAD);
    }

    /**
     * A step of {@code minStep..maxStep} blocks, never longer than the distance to the target, at an angle within
     * {@code spread} of the bearing. The angle is the difference of two uniform draws (a triangle distribution), so
     * steps near the bearing are the most likely and wide ones still happen. Since the step is at most the distance
     * and the angle at most 90 degrees off, a waypoint never lies past the centre along the bearing.
     */
    public static Point next(RandomSource random, double x, double z, double targetX, double targetZ,
                             double minStep, double maxStep, double spread) {
        double dx = targetX - x;
        double dz = targetZ - z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1.0E-6) return new Point(targetX, targetZ);
        double bearing = Math.atan2(dz, dx);
        double angle = bearing + (random.nextDouble() - random.nextDouble()) * Math.min(spread, Math.PI / 2);
        double step = Math.min(distance, minStep + random.nextDouble() * Math.max(0, maxStep - minStep));
        return new Point(x + Math.cos(angle) * step, z + Math.sin(angle) * step);
    }
}
