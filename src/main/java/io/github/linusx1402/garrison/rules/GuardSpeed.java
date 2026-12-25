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

    private GuardSpeed() {}

    /** The modifier to move with: the goal's, or less when the guard would be faster than allowed. */
    public static double limit(double modifier, double baseSpeed, double topSpeed, boolean catchingUp) {
        if (baseSpeed <= 0) return modifier;
        double share = catchingUp ? CATCH_UP_SHARE : modifier <= STROLL_MODIFIER ? STROLL_SHARE : 1;
        return Math.min(modifier, topSpeed * share / baseSpeed);
    }
}
