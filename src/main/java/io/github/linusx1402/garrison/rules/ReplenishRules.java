package io.github.linusx1402.garrison.rules;

/**
 * When a village's building guards are replenished: time and counts in, one action out. No game types, so it is unit tested.
 * Times are overworld game ticks; {@link #NONE} (-1) stands for "no timer".
 */
public final class ReplenishRules {
    public static final long DAY_TICKS = 24_000L;
    public static final long NONE = -1L;

    private ReplenishRules() {}

    public enum Action {
        /** Nothing to do now. */
        WAIT,
        /** Try to spawn one guard. */
        SPAWN
    }

    /** The action and the state to save. */
    public record Decision(Action action, long nextDue, boolean seen) {}

    /** True when the feature is off: 0 days in either bound. */
    public static boolean off(int minDays, int maxDays) {
        return minDays <= 0 || maxDays <= 0;
    }

    /**
     * A random interval in ticks between the two bounds (swapped when min is above max), to the tick.
     *
     * @param fraction a random number in [0, 1)
     * @return the interval, or {@link #NONE} when off
     */
    public static long interval(int minDays, int maxDays, double fraction) {
        if (off(minDays, maxDays)) return NONE;
        long lo = Math.min(minDays, maxDays) * DAY_TICKS;
        long hi = Math.max(minDays, maxDays) * DAY_TICKS;
        double f = Math.clamp(fraction, 0.0, 0.999999999);
        return lo + (long) (f * (hi - lo + 1));
    }

    /**
     * One scan of a village whose target is known and above 0.
     *
     * @param target spots of its garrison buildings
     * @param current building guards present (tracked, member, not owned)
     * @param interval a fresh random interval, {@link #NONE} when off
     */
    public static Decision decide(int target, int current, boolean seen, long nextDue, long now, long interval) {
        if (interval == NONE || target <= 0) return new Decision(Action.WAIT, nextDue, seen);
        if (!seen) {
            // first sight: a full interval, so that the existing guards have been seen first
            if (nextDue == NONE) return new Decision(Action.WAIT, now + interval, false);
            if (now < nextDue) return new Decision(Action.WAIT, nextDue, false);
            // over: from here the normal rules, with the timer due now
        }
        int missing = target - current;
        if (missing <= 0) return new Decision(Action.WAIT, NONE, true);
        if (nextDue == NONE) return new Decision(Action.WAIT, now + interval, true);
        if (now >= nextDue) return new Decision(Action.SPAWN, nextDue, true);
        return new Decision(Action.WAIT, nextDue, true);
    }

    /** A timer never lies farther ahead than the longest interval: a lowered config works at once. */
    public static long clamped(long nextDue, long now, int minDays, int maxDays) {
        return nextDue == NONE ? NONE : Math.min(nextDue, now + Math.max(minDays, maxDays) * DAY_TICKS);
    }

    /** The timer after a spawn was tried: a success starts the next interval if more are missing, a failure keeps it due. */
    public static long afterSpawn(boolean success, int missingBefore, long nextDue, long now, long interval) {
        if (!success) return nextDue;
        return missingBefore - 1 > 0 && interval != NONE ? now + interval : NONE;
    }
}
