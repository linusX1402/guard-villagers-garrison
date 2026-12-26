package io.github.linusx1402.garrison.ai;

import static io.github.linusx1402.garrison.ai.PathSchedule.INTERVAL;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PathScheduleTest {
    private static final int GUARDS = 1000;
    private static final int LIMIT = (GUARDS + INTERVAL - 1) / INTERVAL;
    private static final long START = 123_457;
    private static final int TICKS = INTERVAL * 6;
    private static final int UNCAPPED = Integer.MAX_VALUE;

    /**
     * Every guard wants a path on every one of its goal ticks. Mobs run goals every other tick, on a parity of their
     * own; {@code parity} -1 means every tick. Returns the ticks on which each guard searched.
     */
    private static List<List<Long>> simulate(int[] ids, int[] parity, int cap, int[] perTick) {
        List<List<Long>> searches = new ArrayList<>();
        PathSchedule.Turn[] turns = new PathSchedule.Turn[ids.length];
        for (int i = 0; i < ids.length; i++) {
            turns[i] = new PathSchedule.Turn();
            searches.add(new ArrayList<>());
        }
        PathSchedule.Budget budget = new PathSchedule.Budget();
        for (long tick = START; tick < START + TICKS; tick++) {
            for (int i = 0; i < ids.length; i++) {
                if (parity[i] >= 0 && Math.floorMod(tick, 2) != parity[i]) continue;
                if (turns[i].take(tick, ids[i], budget, cap)) {
                    searches.get(i).add(tick);
                    perTick[(int) (tick - START)]++;
                }
            }
        }
        return searches;
    }

    private static int[] parities(long seed, boolean someEveryTick) {
        Random random = new Random(seed);
        int[] parity = new int[GUARDS];
        for (int i = 0; i < GUARDS; i++) parity[i] = someEveryTick && i % 7 == 0 ? -1 : random.nextInt(2);
        return parity;
    }

    private static int max(int[] values) {
        int max = 0;
        for (int v : values) max = Math.max(max, v);
        return max;
    }

    @Test void consecutiveIdsSpreadOverTheInterval() {
        // Entity ids come from a counter, so guards that spawn together have consecutive ids.
        int[] ids = new int[GUARDS];
        for (int i = 0; i < GUARDS; i++) ids[i] = 5_000 + i;
        int[] perTick = new int[TICKS];
        simulate(ids, parities(1, true), UNCAPPED, perTick);
        // A guard searches on the first or second tick of its slot, depending on its goal parity: a little slack.
        int slack = (int) Math.ceil(3 * Math.sqrt(LIMIT));
        assertTrue(max(perTick) <= LIMIT + slack, "busiest tick " + max(perTick));
    }

    @Test void scatteredIdsSpreadOverTheInterval() {
        int[] ids = new Random(42).ints(GUARDS, 0, Integer.MAX_VALUE).toArray();
        int[] perTick = new int[TICKS];
        simulate(ids, parities(2, false), UNCAPPED, perTick);
        // Random ids fall into the interval's ticks like balls into bins: three standard deviations over the share.
        int slack = (int) Math.ceil(3 * Math.sqrt(LIMIT));
        assertTrue(max(perTick) <= LIMIT + slack, "busiest tick " + max(perTick));
    }

    @Test void everyGuardSearchesOncePerIntervalWhateverItsParity() {
        int[] ids = new int[GUARDS];
        for (int i = 0; i < GUARDS; i++) ids[i] = i - 300;
        List<List<Long>> searches = simulate(ids, parities(3, true), UNCAPPED, new int[TICKS]);
        for (int i = 0; i < GUARDS; i++) {
            List<Long> ticks = searches.get(i);
            assertTrue(ticks.size() >= TICKS / INTERVAL - 1, "guard " + i + " searched " + ticks.size() + " times");
            // The first search may fall on the second tick of a slot that was already open when the guard began.
            assertTrue(ticks.get(1) - ticks.get(0) >= INTERVAL - 1, "first period of guard " + i);
            for (int k = 2; k < ticks.size(); k++) {
                assertEquals(INTERVAL, ticks.get(k) - ticks.get(k - 1), "period of guard " + i);
            }
        }
    }

    @Test void capHoldsAndWaitingGuardsGetTheirTurn() {
        int[] ids = new int[GUARDS];
        for (int i = 0; i < GUARDS; i++) ids[i] = i;
        int cap = 60;
        int[] perTick = new int[TICKS];
        List<List<Long>> searches = simulate(ids, parities(4, true), cap, perTick);
        assertTrue(max(perTick) <= cap, "busiest tick " + max(perTick));
        // 1000 guards fit into 20 ticks of 60 searches, so every guard still searches about once per interval.
        for (int i = 0; i < GUARDS; i++) {
            assertTrue(searches.get(i).size() >= TICKS / INTERVAL - 2, "guard " + i + " searched " + searches.get(i).size());
        }
    }

    @Test void budgetCapsEachTickAndRefillsNextTick() {
        PathSchedule.Budget budget = new PathSchedule.Budget();
        for (int i = 0; i < 3; i++) assertTrue(budget.tryAcquire(10, 3));
        assertFalse(budget.tryAcquire(10, 3));
        assertTrue(budget.tryAcquire(11, 3));
        assertEquals(3, budget.peak());
        budget.resetPeak();
        assertEquals(0, budget.peak());
        assertTrue(budget.tryAcquire(11, 3));
        assertEquals(2, budget.peak());
    }
}
