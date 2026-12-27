package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.ReputationMath.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Plan section 8 defaults, one village, actions spread evenly over each day. */
class ReputationSimulationTest {
    static final double FLOOR = 0.01, MIN = -200, MAX = 1000, THRESHOLD = 100;
    /** A raid at Bad Omen level I; higher levels pay more. */
    static final double RAID_BASE = 40;
    static final Curve TRADE = new Curve(0.95, 12), KILL = new Curve(0.93, 10), RAID = new Curve(0.25, 0.1),
            HELP = new Curve(0.99, 20);

    static final class Player {
        double rep;
        Counter trade = Counter.EMPTY, kill = Counter.EMPTY, raid = Counter.EMPTY, help = Counter.EMPTY;

        void act(Curve curve, double base, long now, int type) {
            Counter a = switch (type) { case 0 -> trade; case 1 -> kill; default -> raid; };
            Result r = reward(rep, base, a, curve, help, HELP, now, FLOOR, MIN, MAX);
            rep = r.reputation();
            help = r.help();
            switch (type) { case 0 -> trade = r.activity(); case 1 -> kill = r.activity(); default -> raid = r.activity(); }
        }

        void day(int day, int trades, int kills, boolean raid) {
            long start = day * TICKS_PER_DAY;
            if (raid) act(RAID, RAID_BASE, start + 1000, 2);
            for (int i = 0; i < trades; i++) act(TRADE, 2, start + 2000 + i * 600L, 0);
            for (int i = 0; i < kills; i++) act(KILL, 2, start + 12000 + i * 600L, 1);
        }
    }

    /** First day (1-based) on which reputation reaches the threshold, or -1. */
    static int daysToThreshold(boolean raidOnDayOne, int maxDays) {
        Player p = new Player();
        for (int d = 0; d < maxDays; d++) {
            p.day(d, 15, 10, raidOnDayOne && d == 0);
            if (p.rep >= THRESHOLD) return d + 1;
        }
        return -1;
    }

    @Test void tradingAndDefendingTakesAFewDays() {
        int days = daysToThreshold(false, 30);
        System.out.println("trade+kill only: " + days + " days");
        assertTrue(days >= 3 && days <= 5, "days = " + days);
    }

    @Test void oneRaidPlusTradingIsFaster() {
        int days = daysToThreshold(true, 30);
        System.out.println("one raid + trade+kill: " + days + " days");
        assertTrue(days >= 2 && days <= 3, "days = " + days);
    }

    @Test void tenRaidsInARowAreNotEnough() {
        Player p = new Player();
        for (int i = 0; i < 10; i++) p.act(RAID, RAID_BASE, i * 100L, 2);
        System.out.println("10 raids: " + p.rep);
        assertTrue(p.rep < THRESHOLD, "rep = " + p.rep);
    }
}
