package io.github.linusx1402.garrison.rules;

/**
 * When a spear guard jabs (a normal spear hit through the melee goal) instead of charging. Pure decision, no world access.
 *
 * <p>The charge only pays when it can reach the spear's kinetic damage threshold. The judgement uses the speed the guard
 * can reach in a charge (movement attribute with effects, the speed cap, the ground it stands on) and never its current
 * velocity, so a charge that has just started is never cancelled for being slow.
 */
public final class SpearJab {
    /** Vanilla scales the kinetic thresholds of non-player attackers by this (KineticWeapon: actionFactor). */
    public static final double MOB_FACTOR = 0.2;
    /**
     * Blocks per second for a movement speed (speed attribute times modifier) of 1. The real speed of a mob on the ground grows
     * with the square of that value; measured in game: 5.4 blocks per second at 0.35.
     */
    public static final double BLOCKS_PER_SECOND = 44.0;
    /** Share of the speed left in water, on soul sand or honey and similar ground (vanilla factors are 0.4 to 0.5). */
    public static final double SLOW_GROUND_SHARE = 0.4;

    private SpearJab() {}

    /**
     * The speed in blocks per second a guard on foot reaches in a charge.
     *
     * @param currentSpeed the movement speed attribute with effects
     * @param baseSpeed    the movement speed attribute without effects, as the speed cap sees it
     * @param modifier     the goal's speed modifier (the charge speed)
     * @param topSpeed     the configured speed cap
     * @param slowGround   in water or on ground that slows
     */
    public static double chargeSpeed(double currentSpeed, double baseSpeed, double modifier, double topSpeed, boolean slowGround) {
        double limited = GuardSpeed.limit(modifier, baseSpeed, topSpeed, false);
        double value = Math.max(0, currentSpeed) * limited;
        double speed = value * value * BLOCKS_PER_SECOND;
        return slowGround ? speed * SLOW_GROUND_SHARE : speed;
    }

    /**
     * Whether a charge at {@code chargeSpeed} reaches the damage threshold against a target that flees at {@code targetAway}
     * blocks per second (negative: it comes towards the guard). A threshold of 0 is always reached.
     */
    /** Ticks a guard saves when it lowers a spear with this vanilla delay: half of it. */
    public static int setupLead(int delayTicks) {
        return delayTicks / 2;
    }

    /** Ticks from the start of the use until a guard's spear can hit. */
    public static int setupTicks(int delayTicks) {
        return delayTicks - setupLead(delayTicks);
    }

    /** Use ticks to draw the spear with: double speed at first, so it is down once the guard's shorter setup is over. */
    public static float shownTicks(float ticks, int delayTicks) {
        return ticks + Math.min(ticks, setupLead(delayTicks));
    }

    /** Whether the spear is lowered in time before the enemy is inside its reach; speeds in blocks per second. */
    public static boolean enoughTime(double distance, double nearReach, double chargeSpeed, double targetAway, int delayTicks) {
        // An enemy that stands or walks off can always be charged; one that runs at the guard may arrive too early.
        return targetAway >= 0 || distance - nearReach >= (chargeSpeed - targetAway) * delayTicks / 20.0;
    }

    public static boolean reachesThreshold(double chargeSpeed, double targetAway, double minSpeed, double minRelativeSpeed) {
        double relative = Math.max(0, chargeSpeed - targetAway);
        return chargeSpeed >= minSpeed * MOB_FACTOR && relative >= minRelativeSpeed * MOB_FACTOR;
    }

    /**
     * @param distance      distance from the guard to the target's body
     * @param minReach      near end of the spear's reach for this guard
     * @param inMeleeRange  the target is within the guard's melee reach
     * @param blocking      the guard holds its shield up
     * @param thresholdMet  a charge would reach the damage threshold
     * @return true when the guard should jab and the spear goal should yield
     */
    public static boolean jabInstead(double distance, double minReach, boolean inMeleeRange, boolean blocking, boolean thresholdMet) {
        return blocking || inMeleeRange || distance < minReach || !thresholdMet;
    }
}
