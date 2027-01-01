package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RaidRewardTest {
    @Test void defaultsGiveFortyToHundred() {
        double[] expected = {40, 55, 70, 85, 100};
        for (int level = 1; level <= 5; level++) assertEquals(expected[level - 1], RaidReward.amount(level, 40, 15), 1e-9);
    }

    @Test void unknownAndLowLevelsCountAsOne() {
        assertEquals(40, RaidReward.amount(0, 40, 15), 1e-9);
        assertEquals(40, RaidReward.amount(-3, 40, 15), 1e-9);
    }

    @Test void highLevelsClampToFive() {
        assertEquals(100, RaidReward.amount(6, 40, 15), 1e-9);
        assertEquals(100, RaidReward.amount(9, 40, 15), 1e-9);
    }

    @Test void customValuesApply() {
        assertEquals(10 + 4 * 2.5, RaidReward.amount(5, 10, 2.5), 1e-9);
        assertEquals(10, RaidReward.amount(1, 10, 2.5), 1e-9);
    }
}
