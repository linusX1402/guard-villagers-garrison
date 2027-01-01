package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.ReputationMath.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** Raids repeat per village: the same village costs decayRaid, each other recent village only decayRaidElsewhere. */
class RaidRepeatTest {
    static final Curve RAID = new Curve(0.5, 0.2), HELP = new Curve(1.0, 0.0);
    static final double ELSEWHERE = 0.75, FLOOR = 0.01, BASE = 100;

    /** A raid at {@code now} in {@code village} (null: none); returns the result for chaining. */
    static RaidResult<String> raid(RaidResult<String> prev, String village, long now) {
        return raidReward(prev.reputation(), BASE, prev.global(), prev.villages(), village, RAID, ELSEWHERE,
                prev.help(), HELP, now, FLOOR, -1000, 100000);
    }

    static RaidResult<String> start() {
        return new RaidResult<>(0, 0, Counter.EMPTY, Map.of(), Counter.EMPTY);
    }

    @Test void firstRaidPaysFull() {
        assertEquals(100, raid(start(), "a", 0).delta(), 1e-9);
    }

    @Test void sameVillageTwiceIsHalf() {
        RaidResult<String> r = raid(raid(start(), "a", 0), "a", 0);
        assertEquals(50, r.delta(), 1e-9);
    }

    @Test void otherVillageIsThreeQuarters() {
        RaidResult<String> r = raid(raid(start(), "a", 0), "b", 0);
        assertEquals(75, r.delta(), 1e-9);
    }

    @Test void thirdVillageIsNinePointSixteenths() {
        RaidResult<String> r = raid(raid(raid(start(), "a", 0), "b", 0), "c", 0);
        assertEquals(56.25, r.delta(), 1e-9);
    }

    @Test void mixedSameAndElsewhere() {
        // a, b, then a again: own count 1 (0.5), elsewhere 1 (0.75)
        RaidResult<String> r = raid(raid(raid(start(), "a", 0), "b", 0), "a", 0);
        assertEquals(100 * 0.5 * 0.75, r.delta(), 1e-9);
    }

    @Test void recoversAfterFiveDays() {
        // each counter 1 drops by 0.2/day: after 2.5 days 0.5 left
        RaidResult<String> first = raid(start(), "a", 0);
        assertEquals(100 * Math.pow(0.5, 0.5), raid(first, "a", 5 * TICKS_PER_DAY / 2).delta(), 1e-9);
        assertEquals(100 * Math.pow(0.75, 0.5), raid(first, "b", 5 * TICKS_PER_DAY / 2).delta(), 1e-9);
    }

    @Test void fullyRecoveredAfterFiveDays() {
        RaidResult<String> first = raid(start(), "a", 0);
        assertEquals(100, raid(first, "a", 5 * TICKS_PER_DAY).delta(), 1e-9);
        assertEquals(100, raid(first, "b", 5 * TICKS_PER_DAY).delta(), 1e-9);
    }

    @Test void neverBelowFloor() {
        RaidResult<String> r = start();
        for (int i = 0; i < 8; i++) r = raid(r, "a", 0);
        assertEquals(BASE * FLOOR, r.delta(), 1e-9);
    }

    @Test void oldGlobalCounterCountsAsElsewhere() {
        RaidResult<String> old = new RaidResult<>(0, 0, new Counter(1, 0), Map.of(), Counter.EMPTY);
        RaidResult<String> r = raid(old, "a", 0);
        assertEquals(75, r.delta(), 1e-9);
        assertEquals(1.0, r.global().count(), 1e-9, "the global counter does not rise for a village raid");
        assertEquals(1.0, r.villages().get("a").count(), 1e-9);
    }

    @Test void raidWithoutVillageUsesGlobalAsOwn() {
        RaidResult<String> r = raid(raid(start(), null, 0), null, 0);
        assertEquals(50, r.delta(), 1e-9);
        assertEquals(2.0, r.global().count(), 1e-9);
        assertTrue(r.villages().isEmpty());
    }

    @Test void recoveredVillagesArePruned() {
        RaidResult<String> first = raid(raid(start(), "a", 0), "b", 0);
        assertEquals(2, first.villages().size());
        RaidResult<String> later = raid(first, "c", 10 * TICKS_PER_DAY);
        assertEquals(Map.of("c", new Counter(1, 10 * TICKS_PER_DAY)), later.villages());
    }
}
