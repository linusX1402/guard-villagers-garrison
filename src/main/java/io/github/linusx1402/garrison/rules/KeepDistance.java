package io.github.linusx1402.garrison.rules;

import java.util.List;

/** Picks where a mounted archer rides to stay clear of the enemies around it. Flat distances, in blocks. */
public final class KeepDistance {
    /** Share of the wanted distance at which the guard starts to ride off; between the two it stands and shoots. */
    public static final double START_SHARE = 0.8;
    /** Passing an enemy closer than this on the way counts against a spot. */
    private static final double SAFE_PASS = 5.0;
    /** A spot must be better than staying by this much. */
    private static final double MIN_GAIN = 1.5;

    public record Point(double x, double z) {
        double distance(Point other) {
            return Math.hypot(x - other.x, z - other.z);
        }
    }

    private KeepDistance() {}

    /** Distance to the nearest enemy; infinite without enemies. */
    public static double nearest(Point at, List<Point> enemies) {
        double best = Double.POSITIVE_INFINITY;
        for (Point enemy : enemies) best = Math.min(best, at.distance(enemy));
        return best;
    }

    public static boolean tooClose(double nearest, double wanted) {
        return nearest < wanted * START_SHARE;
    }

    /**
     * How good a spot is: the distance to the nearest enemy (more than wanted is no better), less for a way that leads close
     * past an enemy and for a spot from which the target is out of range.
     */
    public static double score(Point from, Point spot, List<Point> enemies, Point target, double wanted, double shotRange) {
        double score = Math.min(wanted, nearest(spot, enemies));
        double pass = Double.POSITIVE_INFINITY;
        for (Point enemy : enemies) pass = Math.min(pass, passing(from, spot, enemy));
        // An enemy that is already close cannot be passed at a distance; only getting closer to it counts.
        double allowed = Math.min(SAFE_PASS, nearest(from, enemies));
        score -= 2 * Math.max(0, allowed - pass);
        return score - 2 * Math.max(0, spot.distance(target) - shotRange);
    }

    /** Index of the best spot, or -1 when none is clearly better than staying. */
    public static int pick(Point from, List<Point> spots, List<Point> enemies, Point target, double wanted, double shotRange) {
        int best = -1;
        double bestScore = Math.min(wanted, nearest(from, enemies)) + MIN_GAIN;
        for (int i = 0; i < spots.size(); i++) {
            double score = score(from, spots.get(i), enemies, target, wanted, shotRange);
            if (score > bestScore) {
                best = i;
                bestScore = score;
            }
        }
        return best;
    }

    /** Smallest distance between the enemy and the straight way from one point to the other. */
    static double passing(Point from, Point to, Point enemy) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double length = dx * dx + dz * dz;
        double t = length < 1.0E-9 ? 0 : Math.clamp(((enemy.x - from.x) * dx + (enemy.z - from.z) * dz) / length, 0.0, 1.0);
        return new Point(from.x + t * dx, from.z + t * dz).distance(enemy);
    }
}
