package io.github.linusx1402.garrison.rules;

/** Pure rule that moves a guard's maximum health to the configured value and scales its health by the same ratio. */
public final class HealthSync {
    private static final double EPS = 1e-6;

    private HealthSync() {}

    /** The new base value of max health and the new health. */
    public record Result(double base, double health) {}

    /** The configured maximum health: the base value plus the Hard bonus, if the difficulty is Hard. */
    public static double desired(double guardHealth, double hardBonus, boolean hard) {
        return guardHealth + (hard ? hardBonus : 0.0);
    }

    public static boolean differs(double base, double desired) {
        return Math.abs(base - desired) >= EPS;
    }

    /** Health as a fraction of the real maximum (modifiers included), clamped to 0..1. */
    public static double ratio(double health, double max) {
        if (!(max > 0.0)) return 1.0;
        return Math.max(0.0, Math.min(1.0, health / max));
    }

    /** Health after a change of the maximum to {@code newMax}, with the same ratio; above 0 for a living guard. */
    public static double scaled(double ratio, double newMax) {
        double h = Math.min(ratio * newMax, newMax);
        return h > 0.0 ? h : Math.min(0.01, newMax);
    }

    /**
     * @param base the saved base value of max health
     * @param max the real maximum, modifiers included
     * @param health current health
     * @param desired the configured base value
     * @return unchanged when the base already matches; otherwise the base is set to {@code desired} and the health
     *     scaled by the ratio (additive modifiers assumed when estimating the new maximum)
     */
    public static Result plan(double base, double max, double health, double desired) {
        if (!differs(base, desired)) return new Result(base, health);
        return new Result(desired, scaled(ratio(health, max), max + (desired - base)));
    }
}
