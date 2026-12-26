package io.github.linusx1402.garrison.ai;

/**
 * When a guard on duty may run a path search. Each guard has its own slot in every {@link #INTERVAL}, chosen by its
 * entity id, so many guards never search in the same tick. On top of that each level allows at most
 * {@code maxPathSearchesPerTick} duty searches per tick (a GarrisonConfig value, passed in as {@code cap}); a guard
 * over the limit tries again on its next goal tick. A search through a fenced maze measured 0.5 to 1.4 ms
 * (DECISIONS.md), so the default 6 keeps duty planning to a few milliseconds of the 50 ms tick even when hundreds of
 * guards set out at once.
 *
 * <p>Why not off the server thread: see DECISIONS.md, "Guard behaviour". Pure logic, no Minecraft types, so it can
 * be unit tested.
 */
public final class PathSchedule {
    /** Ticks between two path searches of one guard. */
    public static final int INTERVAL = 20;
    /**
     * A slot stays open this many ticks. Mobs run most goals only every other tick (which one depends on the mob),
     * so a slot of one tick would be missed by half the guards for good.
     */
    static final int WINDOW = 2;

    private PathSchedule() {}

    /** The start of the guard's latest slot at or before {@code tick}: one tick in every {@code interval}. */
    public static long slotStart(long tick, int entityId, int interval) {
        return tick - Math.floorMod(tick + entityId, interval);
    }

    /** One guard's turn: at most one search per slot, plus the retries the budget forced. */
    public static final class Turn {
        private long usedSlot = Long.MIN_VALUE;
        private boolean waiting;

        /** True if the guard may search now; takes the search from the budget. Call only when it wants a path. */
        public boolean take(long now, int entityId, Budget budget, int cap) {
            long slot = slotStart(now, entityId, INTERVAL);
            if (!waiting && (now - slot >= WINDOW || slot == usedSlot)) return false;
            if (!budget.tryAcquire(now, cap)) {
                waiting = true;
                return false;
            }
            usedSlot = slot;
            waiting = false;
            return true;
        }

        /** Forgets a pending retry, for example when the guard stops wanting a path. */
        public void reset() {
            waiting = false;
        }
    }

    /** Counts the searches of one level within a tick. Server thread only. */
    public static final class Budget {
        private long tick = Long.MIN_VALUE;
        private int used;
        private int peak;

        /** Takes one search from this tick's allowance; false once {@code cap} searches ran this tick. */
        public boolean tryAcquire(long now, int cap) {
            if (now != tick) {
                tick = now;
                used = 0;
            }
            if (used >= cap) return false;
            used++;
            peak = Math.max(peak, used);
            return true;
        }

        /** Most searches seen in one tick since the last {@link #resetPeak()}; read by tests. */
        public int peak() {
            return peak;
        }

        public void resetPeak() {
            peak = 0;
        }
    }
}
