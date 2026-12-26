package io.github.linusx1402.garrison.rules;

import java.util.OptionalDouble;

/**
 * The speed arithmetic of a horse ridden by a guard. A mob moves at about 43.2 * value^2 blocks/s (value = speed attribute
 * times the goal's speed modifier), a horse ridden by a player at 43.2 * attribute. So that a goal modifier of 1.0 gives the
 * speed a player gets, the attribute of the ridden horse is set to sqrt(factor * raw) (raw = the attribute without our own
 * modifier and without the base mod's compensator).
 */
public final class MountedSpeedRules {
    /** Blocks per second of a mob whose speed attribute times modifier is 1.0 (measured). */
    public static final double BLOCKS_PER_SECOND = 43.2;
    /** Distance (blocks, from the guard's eye) a mob's spear reaches at most. */
    public static final double SPEAR_REACH = 2.25;

    private MountedSpeedRules() {}

    /** The attribute value without the given ADD_MULTIPLIED_TOTAL modifiers, which multiply it by (1 + amount) each. */
    public static double raw(double current, double... multipliedTotalAmounts) {
        double divisor = 1.0;
        for (double amount : multipliedTotalAmounts) divisor *= 1.0 + amount;
        return divisor == 0.0 ? 0.0 : current / divisor;
    }

    /** The ADD_MULTIPLIED_TOTAL amount that turns {@code raw} into sqrt(factor * raw); empty when raw is unusable (stunned). */
    public static OptionalDouble amount(double factor, double raw) {
        if (!(raw > 1.0E-9) || !(factor > 0.0)) return OptionalDouble.empty();
        return OptionalDouble.of(Math.sqrt(factor / raw) - 1.0);
    }

    /** Ground speed (blocks/s) of a mob with this attribute value that walks at this goal modifier. */
    public static double groundSpeed(double attributeValue, double speedModifier) {
        double v = attributeValue * speedModifier;
        return BLOCKS_PER_SECOND * v * v;
    }

    /**
     * Distance at which a charge must start so the spear is past its delay before contact: at least {@code minimum}, else
     * reach + the way covered during the delay + a small margin.
     */
    public static double approachDistance(double minimum, double blocksPerSecond, int delayTicks) {
        return Math.max(minimum, SPEAR_REACH + blocksPerSecond * delayTicks / 20.0 + 1.0);
    }
}
