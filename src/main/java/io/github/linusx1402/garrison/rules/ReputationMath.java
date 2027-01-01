package io.github.linusx1402.garrison.rules;

import java.util.HashMap;
import java.util.Map;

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

    /** Outcome of a raid reward: the new reputation, the global raid counter, the per-village counters and the help counter. */
    public record RaidResult<K>(double reputation, double delta, Counter global, Map<K, Counter> villages, Counter help) {}

    /**
     * Applies the reward for a won raid. A raid in village {@code village} weighs
     * {@code decay^count(village) * decayElsewhere^(counts of all other villages + the old global counter)}, never below
     * {@code floor}; afterwards only {@code count(village)} rises. The global counter only fades (it comes from saves
     * from before raids were counted per village). A raid without a village ({@code village == null}) uses the global
     * counter as its own, counts all village counters as elsewhere, and raises the global counter. Villages whose
     * counter has recovered to 0 are dropped from the result.
     */
    public static <K> RaidResult<K> raidReward(double reputation, double base, Counter global, Map<K, Counter> villages, K village,
                                               Curve raidCurve, double decayElsewhere, Counter help, Curve helpCurve,
                                               long now, double floor, double min, double max) {
        Counter g = recover(global, now, raidCurve);
        Counter h = recover(help, now, helpCurve);
        Map<K, Counter> recovered = new HashMap<>();
        double elsewhere = village == null ? 0.0 : g.count();
        double own = village == null ? g.count() : 0.0;
        for (Map.Entry<K, Counter> e : villages.entrySet()) {
            Counter c = recover(e.getValue(), now, raidCurve);
            if (e.getKey().equals(village)) own = c.count();
            else elsewhere += c.count();
            recovered.put(e.getKey(), c);
        }
        double weight = Math.max(floor, Math.pow(raidCurve.decay(), own) * Math.pow(decayElsewhere, elsewhere));
        double delta = base * weight * multiplier(h.count(), helpCurve.decay(), floor);
        double next = clamp(reputation + delta, min, max);
        if (village == null) {
            g = new Counter(g.count() + 1, g.lastTick());
        } else {
            recovered.put(village, new Counter(own + 1, now));
        }
        recovered.values().removeIf(c -> c.count() <= 0.0);
        return new RaidResult<>(next, next - reputation, g, Map.copyOf(recovered), new Counter(h.count() + 1, h.lastTick()));
    }

    /** Penalties skip the multipliers and the counters. {@code penalty} is a positive number. */
    public static double penalise(double reputation, double penalty, double min, double max) {
        return clamp(reputation - Math.abs(penalty), min, max);
    }
}
