package io.github.linusx1402.garrison.rules;

/**
 * How fast a guard on foot may go. A mob's movement speed is its base speed times the modifier of the goal that moves it,
 * and the real speed grows with about the square of that, so the base mod's guards (base 0.5, modifiers up to 1.2) ran
 * about twice as fast as a vindicator (0.35) in some goals.
 */
public final class GuardSpeed {
    /** Goal modifiers up to this one are a stroll. */
    static final double STROLL_MODIFIER = 0.5;
    /** A stroll's share of the top speed, as for a vindicator. */
    static final double STROLL_SHARE = 0.6;
    /** A follower that fell behind may go this much over the top speed, so it doesn't lose a sprinting player. */
    static final double CATCH_UP_SHARE = 1.15;

    /**
     * What a raised shield leaves of the speed value. The real speed grows with the square of it, so this is about 0.7 of the
     * real pace.
     */
    static final double BLOCKING_SHARE = Math.sqrt(0.7);
    /** The base mod's item-use slowdown (Guard.USE_ITEM_SPEED_PENALTY, ADD_VALUE, -0.25) while a shield is up. */
    public static final double USE_ITEM_PENALTY = 0.25;

    /** What drawing a bow or loading a crossbow leaves of the real pace on foot (a player keeps 0.2). */
    public static final double DRAWING_PACE = 0.3;
    /** The same as an amount on the speed attribute: the real pace grows with the square of it. */
    public static final double DRAWING_MODIFIER = Math.sqrt(DRAWING_PACE) - 1.0;

    private GuardSpeed() {}

    /** The modifier to move with: the goal's, or less when the guard would be faster than allowed. */
    public static double limit(double modifier, double baseSpeed, double topSpeed, boolean catchingUp) {
        return limit(modifier, baseSpeed, topSpeed, catchingUp, false);
    }

    /**
     * As above. While blocking the base mod already took {@link #USE_ITEM_PENALTY} off the speed attribute, so the modifier
     * is raised to make up for that: the guard goes at {@link #BLOCKING_SHARE} of the speed it would have without the shield.
     */
    public static double limit(double modifier, double baseSpeed, double topSpeed, boolean catchingUp, boolean blocking) {
        if (baseSpeed <= 0) return modifier;
        if (blocking) {
            double effective = baseSpeed - USE_ITEM_PENALTY;
            if (effective <= 0) return modifier;
            return limit(modifier, baseSpeed, topSpeed, catchingUp, false) * baseSpeed * BLOCKING_SHARE / effective;
        }
        double share = catchingUp ? CATCH_UP_SHARE : modifier <= STROLL_MODIFIER ? STROLL_SHARE : 1;
        return Math.min(modifier, topSpeed * share / baseSpeed);
    }
}
