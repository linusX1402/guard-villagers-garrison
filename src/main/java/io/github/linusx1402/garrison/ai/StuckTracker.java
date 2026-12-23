package io.github.linusx1402.garrison.ai;

/**
 * Counts a guard's failed attempts to reach its duty target and decides when it counts as stuck (Phase 1.2). A stuck
 * guard holds where it gave up; every {@code retryTicks} it gets one more attempt. Reaching the target, or a new
 * order, clears everything.
 *
 * <p>Pure logic, no Minecraft types: the config values are passed in, so it can be unit tested.
 */
public final class StuckTracker {
    private int failures;
    private boolean stuck;
    private boolean retrying;
    private long retryAt;

    /**
     * One failed attempt (a path that led nowhere, or a trip given up).
     *
     * @return true if the guard is stuck after it (it just became stuck, or a retry failed)
     */
    public boolean failed(long now, int stuckAfter, int retryTicks) {
        failures++;
        // A failed retry keeps the guard stuck even if the config was raised since.
        if (failures < stuckAfter && !stuck) return false;
        stuck = true;
        retrying = false;
        retryAt = now + retryTicks;
        return true;
    }

    /** The target was reached: not stuck, and the count starts again. */
    public void reached() {
        clear();
    }

    public void clear() {
        failures = 0;
        stuck = false;
        retrying = false;
        retryAt = 0;
    }

    public boolean stuck() {
        return stuck;
    }

    /**
     * True while a stuck guard should hold where it is. At {@code retryAt} this turns false and the guard has one
     * attempt; it holds again only when that attempt fails ({@link #failed}).
     */
    public boolean holds(long now) {
        if (!stuck) return false;
        if (!retrying && now >= retryAt) retrying = true;
        return !retrying;
    }

    /** True while a stuck guard makes its retry attempt. */
    public boolean retrying() {
        return stuck && retrying;
    }

    public int failures() {
        return failures;
    }

    public long retryAt() {
        return retryAt;
    }

    /** Restores a saved stuck state: stuck, the next retry at {@code retryAt}. */
    public void restore(long retryAt) {
        this.stuck = true;
        this.retrying = false;
        this.retryAt = retryAt;
        this.failures = 0;
    }
}
