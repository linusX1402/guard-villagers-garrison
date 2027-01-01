package io.github.linusx1402.garrison.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.support.SmithRepair.Day;
import org.junit.jupiter.api.Test;

class SmithRepairTest {
    @Test
    void amountIsAShareOfTheMaximum() {
        assertEquals(50, SmithRepair.amount(250, 0.20)); // an iron sword, novice
        assertEquals(125, SmithRepair.amount(250, 0.50));
        assertEquals(1, SmithRepair.amount(1, 0.01));
    }

    @Test
    void onlyItemsAtOrBelowHalfAreRepaired() {
        assertTrue(SmithRepair.needsRepair(125, 250));
        assertTrue(SmithRepair.needsRepair(200, 250));
        assertFalse(SmithRepair.needsRepair(124, 250));
        assertFalse(SmithRepair.needsRepair(0, 0));
    }

    @Test
    void repairNeverGoesBelowZeroDamage() {
        assertEquals(0, SmithRepair.repaired(30, 50));
        assertEquals(100, SmithRepair.repaired(150, 50));
    }

    @Test
    void aSmithHelpsItsDailyNumberOfGuards() {
        long today = SmithRepair.dayOf(50_000L);
        assertEquals(2, today);
        assertTrue(SmithRepair.mayHelp(Day.NONE, today, 3));
        assertTrue(SmithRepair.mayHelp(new Day(today, 2), today, 3));
        assertFalse(SmithRepair.mayHelp(new Day(today, 3), today, 3));
        assertTrue(SmithRepair.mayHelp(new Day(today - 1, 3), today, 3), "a new day starts at zero");
    }

    @Test
    void theDayRoundTripsAndOldWorldsHaveNone() {
        Day day = new Day(7L, 2);
        var json = Day.CODEC.encodeStart(JsonOps.INSTANCE, day).getOrThrow();
        assertEquals(day, Day.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        assertEquals(0, Day.NONE.countOn(0L));
    }
}
