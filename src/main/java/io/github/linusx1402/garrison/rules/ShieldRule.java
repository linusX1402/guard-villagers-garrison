package io.github.linusx1402.garrison.rules;

/**
 * When a guard with a shield and a melee weapon blocks against ranged attackers. Pure decision, no world access.
 * Without a ranged threat the base mod's own result stays ({@link Verdict#DEFER}).
 */
public final class ShieldRule {
    /** A raised shield stays up this long after the last reason, unless the guard swings (then the base cooldown applies). */
    public static final int HOLD_TICKS = 10;
    /** A projectile counts as "coming" when it reaches the guard within this many ticks. */
    public static final int LOOKAHEAD_TICKS = 10;
    /** Within this distance to its target a guard is in strike range and keeps looking at it while blocking. */
    public static final double STRIKE_RANGE = 3.0;

    public enum Verdict { DEFER, RAISE, LOWER }

    public record Step(Verdict verdict, long holdUntil) {}

    private ShieldRule() {}

    /**
     * @param rangedInvolved the target or another hostile aiming at this guard is a ranged attacker
     * @param cooldownActive the base mod's shield cooldown after a swing is running
     * @param shotComing     a shot is being drawn or a projectile is on its way
     * @param holdUntil      game time until which a raised shield is held, from the previous step
     */
    public static Step decide(boolean rangedInvolved, boolean cooldownActive, boolean shotComing, long now, long holdUntil) {
        if (!rangedInvolved || cooldownActive) return new Step(Verdict.DEFER, 0);
        if (shotComing) return new Step(Verdict.RAISE, now + HOLD_TICKS);
        if (now < holdUntil) return new Step(Verdict.RAISE, holdUntil);
        return new Step(Verdict.LOWER, 0);
    }

    /** Witches never make a guard block: not as target, as another attacker, nor through their potions. */
    public static boolean ignoresAttacker(boolean witch) {
        return witch;
    }

    /** Against a witch the shield stays down, unless another mob is attacking the guard: then the normal rule decides. */
    public static boolean shieldDownVsWitch(boolean targetIsWitch, boolean otherAttacker) {
        return targetIsWitch && !otherAttacker;
    }

    /**
     * A spear guard on foot keeps its distance instead of blocking: the base mod raises the shield against anything within 4
     * blocks, which ended every charge. Not against creepers (ravagers are handled by {@link RavagerRules}), nor with the base setting "always raise".
     */
    public static boolean shieldDownForCharge(boolean spearOnFoot, boolean creeper, boolean alwaysRaise) {
        return spearOnFoot && !creeper && !alwaysRaise;
    }

    /** A blocking guard turns towards the threat, except when its target is in strike range (it keeps facing that). */
    public static boolean faceThreat(boolean raising, boolean targetInStrikeRange) {
        return raising && !targetInStrikeRange;
    }

    /**
     * Whether a projectile at (p) with velocity (v) per tick passes within {@code radius} of (c) within
     * {@code maxTicks} ticks, assuming straight flight.
     */
    public static boolean arrives(double px, double py, double pz, double vx, double vy, double vz,
                                  double cx, double cy, double cz, double radius, int maxTicks) {
        double speed2 = vx * vx + vy * vy + vz * vz;
        if (speed2 < 1.0e-6) return false;
        double dx = cx - px, dy = cy - py, dz = cz - pz;
        double t = (dx * vx + dy * vy + dz * vz) / speed2;
        if (t <= 0 || t > maxTicks) return false;
        double mx = px + vx * t - cx, my = py + vy * t - cy, mz = pz + vz * t - cz;
        return mx * mx + my * my + mz * mz <= radius * radius;
    }
}
