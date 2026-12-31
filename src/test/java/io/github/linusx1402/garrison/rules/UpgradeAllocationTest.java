package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** M4-S2: the split of inventory stacks over cost entries. */
class UpgradeAllocationTest {
    private static int rowSum(int[] r) {
        int t = 0;
        for (int v : r) t += v;
        return t;
    }

    @Test
    void sharedStackIsNotCountedTwice() {
        // Entry 0 = any log (tag), entry 1 = oak log (item); one stack of 10 oak logs matches both.
        int[][] a = UpgradeAllocation.allocate(new int[] {6, 6}, new int[] {10}, (i, j) -> true);
        assertEquals(10, rowSum(a[0]) + rowSum(a[1]), "10 logs pay 10, not 12");
    }

    @Test
    void picksTheSplitThatPaysEverything() {
        // Stack 0 oak (10): matches tag and item. Stack 1 birch (6): matches only the tag. Needs: tag 6, oak 10.
        // Greedy in entry order would give the tag the oak stack first and leave the item short.
        int[][] a = UpgradeAllocation.allocate(new int[] {6, 10}, new int[] {10, 6},
                (i, j) -> i == 0 || j == 0);
        assertEquals(6, rowSum(a[0]));
        assertEquals(10, rowSum(a[1]));
        assertEquals(10, a[1][0]);
        assertEquals(6, a[0][1]);
    }

    @Test
    void neverGivesMoreThanNeededOrHeld() {
        int[][] a = UpgradeAllocation.allocate(new int[] {5}, new int[] {3, 4}, (i, j) -> true);
        assertEquals(5, rowSum(a[0]));
        assertTrue(a[0][0] <= 3 && a[0][1] <= 4);
        int[][] b = UpgradeAllocation.allocate(new int[] {50}, new int[] {3, 4}, (i, j) -> true);
        assertEquals(7, rowSum(b[0]));
    }

    @Test
    void emptyInventoryGivesNothing() {
        int[][] a = UpgradeAllocation.allocate(new int[] {5}, new int[] {0, 0}, (i, j) -> true);
        assertEquals(0, rowSum(a[0]));
    }
}
