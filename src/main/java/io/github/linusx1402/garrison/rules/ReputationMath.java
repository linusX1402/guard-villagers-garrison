package io.github.linusx1402.garrison.rules;

/** Diminishing returns for reputation. No Minecraft classes, no config access: all numbers are passed in. */
public final class ReputationMath {
    public static final long TICKS_PER_DAY = 24000L;

    private ReputationMath() {}

    /** Per-action decay: each repeat multiplies the reward by {@code decay}; the count falls by {@code recoveryPerDay}. */
    public record Curve(double decay, double recoveryPerDay) {}

    /** A repeat counter and the game time it was last brought up to date. */
    public record Counter(double count, long lastTick) {
        public static final Counter EMPTY = new Counter(0, 0);
    }

    /** Outcome of one reward: the (already clamped) new reputation and the updated counters. */
    public record Result(double reputation, double delta, Counter activity, Counter help) {}

    public static double recoveredCount(double count, long elapsedTicks, double recoveryPerDay) {
        long elapsed = Math.max(0L, elapsedTicks);
        return Math.max(0.0, count - recoveryPerDay * elapsed / TICKS_PER_DAY);
    }

    public static double multiplier(double recoveredCount, double decay, double floor) {
        return Math.max(floor, Math.pow(decay, recoveredCount));
    }

    /** Brings a counter up to {@code now}. A clock that went backwards counts as no time passed. */
    public static Counter recover(Counter c, long now, Curve curve) {
        return new Counter(recoveredCount(c.count(), now - c.lastTick(), curve.recoveryPerDay()), Math.max(now, c.lastTick()));
    }

    public static double clamp(double value, double min, double max) {
        return Math.min(max, Math.max(min, value));
    }

    /** Applies a reward: base * activity multiplier * help multiplier, then both counters rise by 1. */
    public static Result reward(double reputation, double base, Counter activity, Curve activityCurve,
                                Counter help, Curve helpCurve, long now, double floor, double min, double max) {
        Counter a = recover(activity, now, activityCurve);
        Counter h = recover(help, now, helpCurve);
        double delta = base * multiplier(a.count(), activityCurve.decay(), floor) * multiplier(h.count(), helpCurve.decay(), floor);
        double next = clamp(reputation + delta, min, max);
        return new Result(next, next - reputation, new Counter(a.count() + 1, a.lastTick()), new Counter(h.count() + 1, h.lastTick()));
    }

    /** Penalties skip the multipliers and the counters. {@code penalty} is a positive number. */
    public static double penalise(double reputation, double penalty, double min, double max) {
        return clamp(reputation - Math.abs(penalty), min, max);
    }
}
