package io.github.linusx1402.garrison.rules;

public final class LeashMath {
    /** A guard always defends itself against targets this close, wherever it is. */
    public static final double SELF_DEFENCE_RANGE = 3.0;
    /** Enemies this close to the guard are fought a bit beyond the chase limit too, so it does not walk past them or break off. */
    public static final double CLOSE_RANGE = 8.0;
    /** How far beyond the chase limit (plus reach) that goes; further out an enemy could lure the guard away. */
    public static final double CLOSE_EXTRA = 8.0;

    private LeashMath() {}

    /** Distances to the zone are 0 inside it. */
    public static boolean beyondLeash(double distanceToZone, double chaseLimit) {
        return distanceToZone > chaseLimit;
    }

    /**
     * Whether a guard with a zone may fight this target. It depends on where the enemy is, not on whether the guard is on its
     * way back: a guard that had left its post ignored everything until it stood there again.
     */
    public static boolean mayTarget(double targetDistanceToZone, double chaseLimit, double weaponReach, double targetDistanceToGuard) {
        double limit = chaseLimit + weaponReach;
        return targetDistanceToZone <= limit
                || targetDistanceToGuard <= SELF_DEFENCE_RANGE
                || targetDistanceToGuard <= CLOSE_RANGE && targetDistanceToZone <= limit + CLOSE_EXTRA;
    }

    /**
     * A mounted guard on a post rides away between charges. The enemy that attacks it (or the one it already fights) stays
     * a target while it is no further than the chase limit, the weapon reach and this room from the zone; further out it
     * is given up.
     */
    public static boolean mayKeepFighting(double targetDistanceToZone, double chaseLimit, double weaponReach, double room) {
        return targetDistanceToZone <= chaseLimit + weaponReach + room;
    }
}
