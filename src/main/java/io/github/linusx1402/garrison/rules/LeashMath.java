package io.github.linusx1402.garrison.rules;

public final class LeashMath {
    /** While returning, a guard still defends itself against targets this close. */
    public static final double SELF_DEFENCE_RANGE = 3.0;

    private LeashMath() {}

    /** Distances to the zone are 0 inside it. */
    public static boolean beyondLeash(double distanceToZone, double chaseLimit) {
        return distanceToZone > chaseLimit;
    }

    public static boolean mayTarget(double targetDistanceToZone, double chaseLimit, double weaponReach,
                                    boolean returning, double targetDistanceToGuard) {
        if (returning) {
            return targetDistanceToZone <= 0 || targetDistanceToGuard <= SELF_DEFENCE_RANGE;
        }
        return targetDistanceToZone <= chaseLimit + weaponReach;
    }
}
