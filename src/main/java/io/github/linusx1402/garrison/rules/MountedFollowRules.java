package io.github.linusx1402.garrison.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * The pure decisions of a guard that follows its leader on horseback: when to start and stop (with hysteresis so it does
 * not stutter at the border), how fast to go, and whether to teleport. Distances are in blocks.
 */
public final class MountedFollowRules {
    /** Speed modifier of the normal follow (measured: about 7 blocks/s for an average horse, a sprinting player makes 5.6). */
    public static final double FOLLOW_SPEED = 0.5;
    /** Speed modifier above the catch-up distance (measured: about 11 blocks/s, the horse tops out near there). */
    public static final double CATCH_UP_SPEED = 0.75;
    /** Speed modifier inside {@link #SLOW_ZONE} blocks of the stop distance, so the horse does not coast past it. */
    public static final double SLOW_SPEED = 0.25;
    public static final double SLOW_ZONE = 3.0;

    private MountedFollowRules() {}

    public enum Step {
        /** Stays put: not following and close enough. */
        IDLE,
        /** The leader got further than the start distance: begin to move. */
        START,
        /** Keeps moving: still further than the stop distance. */
        FOLLOWING,
        /** Came closer than the stop distance: stop moving. */
        STOP
    }

    /** {@code moving}: whether the guard is currently following (the state before this tick). */
    public static Step step(boolean moving, double distance, double startDistance, double stopDistance) {
        if (!moving) return distance > startDistance ? Step.START : Step.IDLE;
        return distance <= stopDistance ? Step.STOP : Step.FOLLOWING;
    }

    public static double speed(double distance, double catchUpDistance, double stopDistance) {
        if (distance > catchUpDistance) return CATCH_UP_SPEED;
        return distance <= stopDistance + SLOW_ZONE ? SLOW_SPEED : FOLLOW_SPEED;
    }

    /** The stop distance kept below the start distance (at least 1 block of hysteresis), whatever the config says. */
    public static double stopDistance(double startDistance, double stopDistance) {
        return Math.max(0.5, Math.min(stopDistance, startDistance - 1.0));
    }

    /** The teleport distance kept at least at the start distance and 8 blocks (the placement ring reaches 7 blocks diagonally). */
    public static double teleportDistance(double startDistance, double teleportDistance) {
        return Math.max(teleportDistance, Math.max(startDistance, 8.0));
    }

    /** Everything but the spot: same dimension, leader not flying, guard not in a fight, and far enough. */
    public static boolean wantsTeleport(double distance, double teleportDistance, boolean sameDimension, boolean leaderFlying, boolean inFight) {
        return sameDimension && !leaderFlying && !inFight && distance > teleportDistance;
    }

    /** Without a clear spot there is no teleport: the guard keeps catching up. */
    public static boolean shouldTeleport(double distance, double teleportDistance, boolean sameDimension, boolean leaderFlying, boolean inFight,
            boolean hasSpot) {
        return hasSpot && wantsTeleport(distance, teleportDistance, sameDimension, leaderFlying, inFight);
    }

    /** Horizontal offsets of the square rings {@code minRadius..maxRadius} around a centre, closest ring first. */
    public static List<int[]> ringOffsets(int minRadius, int maxRadius) {
        List<int[]> out = new ArrayList<>();
        for (int r = minRadius; r <= maxRadius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == r) out.add(new int[] {dx, dz});
                }
            }
        }
        return out;
    }
}
