package io.github.linusx1402.garrison.rules;

public final class LeashMath {
    /** While returning, a guard still defends itself against targets this close. */
    public static final double SELF_DEFENCE_RANGE = 3.0;

    /** How far a mounted spear guard gets from an enemy when it rides away for its next charge, with room to turn. */
    public static final double RIDE_OUT = 16.0;

    private LeashMath() {}

    /**
     * How far from its zone a guard may get before it is called back. Riding away between two charges is part of a mounted
     * spear attack, not a chase: as long as the enemy itself is close enough to the zone, the guard may go further.
     */
    public static double leash(double chaseLimit, boolean mountedCharge, double targetDistanceToZone, double weaponReach) {
        return mountedCharge && targetDistanceToZone <= chaseLimit + weaponReach ? chaseLimit + weaponReach + RIDE_OUT : chaseLimit;
    }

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
