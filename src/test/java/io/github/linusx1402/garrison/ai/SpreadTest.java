package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class SpreadTest {
    private static BlockPos at(int x, int z) {
        return new BlockPos(x, 64, z);
    }

    @Test
    void nearestIsFlatAndInfiniteWithoutOthers() {
        assertEquals(5, Spread.nearest(at(0, 0), List.of(at(3, 4), at(50, 0))), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, Spread.nearest(at(0, 0), List.of()));
    }

    @Test
    void farthestPicksTheCandidateAwayFromTheOthers() {
        List<BlockPos> others = List.of(at(0, 0), at(10, 0));
        assertEquals(at(100, 0), Spread.farthest(List.of(at(5, 5), at(100, 0), at(-20, 0)), others));
        assertNull(Spread.farthest(List.of(), others));
        assertEquals(at(1, 1), Spread.farthest(List.of(at(1, 1), at(2, 2)), List.of()));
    }

    @Test
    void crowdedNeedsTwoCloseGuards() {
        assertFalse(Spread.crowded(at(0, 0), List.of(at(5, 0))));
        assertFalse(Spread.crowded(at(0, 0), List.of(at(5, 0), at(40, 0))));
        assertTrue(Spread.crowded(at(0, 0), List.of(at(5, 0), at(0, 16))));
    }

    @Test
    void crowdedGuardsTripMoreOften() {
        assertEquals(8, Spread.tripChance(8, false));
        assertEquals(3, Spread.tripChance(8, true));
        assertEquals(2, Spread.tripChance(2, true));
    }

    @Test
    void strollWeightFallsTowardsOthers() {
        List<BlockPos> others = List.of(at(0, 0));
        assertTrue(Spread.strollWeight(0.5, at(2, 0), others) < Spread.strollWeight(0.5, at(30, 0), others));
        assertEquals(0.5, Spread.strollWeight(0.5, at(30, 0), others), 1e-9);
        assertEquals(0.5, Spread.strollWeight(0.5, at(30, 0), List.of()), 1e-9);
    }
}
