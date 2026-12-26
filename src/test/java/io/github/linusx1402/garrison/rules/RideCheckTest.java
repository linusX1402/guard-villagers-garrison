package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.Rideable.Kind;
import io.github.linusx1402.garrison.rules.Rideable.Reason;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RideCheckTest {
    @Test
    void legLimitFormula() {
        // foot 10, factor 1.5, slack 8 -> limit 23.
        assertTrue(RideCheck.legRideable(OptionalDouble.of(23), 10, 1.5, 8));
        assertFalse(RideCheck.legRideable(OptionalDouble.of(23.01), 10, 1.5, 8));
        assertTrue(RideCheck.legRideable(OptionalDouble.of(0), 0, 1.5, 8));
        assertFalse(RideCheck.legRideable(OptionalDouble.empty(), 10, 1.5, 8));
    }

    private static Set<Long> cells(int x0, int z0, int x1, int z1) {
        Set<Long> s = new HashSet<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) s.add(RideCheck.pack(x, z));
        return s;
    }

    @Test
    void packRoundTripsNegatives() {
        long p = RideCheck.pack(-5, -7);
        assertEquals(-5, RideCheck.unpackX(p));
        assertEquals(-7, RideCheck.unpackZ(p));
    }

    @Test
    void areaNeedsShareAndATwoByTwoPatch() {
        assertTrue(RideCheck.areaRideable(cells(0, 0, 2, 2), 9, 0.5));
        assertTrue(RideCheck.areaRideable(cells(-3, -3, -1, -1), 12, 0.5));
        assertFalse(RideCheck.areaRideable(cells(0, 0, 2, 2), 30, 0.5));
        assertFalse(RideCheck.areaRideable(Set.of(), 9, 0.5));
        assertFalse(RideCheck.areaRideable(cells(0, 0, 2, 2), 0, 0.5));
    }

    @Test
    void twoDisconnectedStripsFail() {
        Set<Long> strips = cells(0, 0, 0, 5);
        strips.addAll(cells(3, 0, 3, 5));
        assertFalse(RideCheck.areaRideable(strips, 12, 0.5));
    }

    @Test
    void largestPatchDecides() {
        // A 2x2 block exists, but the largest patch is a long 1-wide strip: rejected by the "largest patch" rule.
        Set<Long> s = cells(0, 0, 0, 9);
        s.addAll(cells(5, 5, 6, 6));
        assertFalse(RideCheck.areaRideable(s, 14, 0.5));
    }

    @Test
    void blockersCapAndDedupe() {
        RideableTest.TestGrid g = new RideableTest.TestGrid().fill(0, 1, 0, 9, 3, 9, Kind.LADDER);
        List<BlockPos> path = new ArrayList<>();
        for (int i = 0; i < 3; i++) path.add(new BlockPos(5, 1, 5));
        List<RideCheck.Blocker> b = RideCheck.findBlockers(g, path, RideCheck.MAX_BLOCKERS);
        assertEquals(1, b.size());
        List<BlockPos> long1 = new ArrayList<>();
        for (int x = 1; x < 9; x++) long1.add(new BlockPos(x, 1, 5));
        assertEquals(3, RideCheck.findBlockers(g, long1, 3).size());
    }

    @Test
    void ladderOnPathIsReported() {
        RideableTest.TestGrid g = new RideableTest.TestGrid().fill(5, 1, 5, 5, 3, 5, Kind.LADDER);
        List<BlockPos> path = List.of(new BlockPos(2, 1, 5), new BlockPos(3, 1, 5), new BlockPos(5, 1, 5), new BlockPos(8, 1, 5));
        List<RideCheck.Blocker> b = RideCheck.findBlockers(g, path, RideCheck.MAX_BLOCKERS);
        assertTrue(b.stream().anyMatch(x -> x.reason() == Reason.LADDER && x.pos().getX() == 5 && x.pos().getZ() == 5));
        assertTrue(b.stream().allMatch(x -> x.reason() == Reason.LADDER));
    }

    @Test
    void cleanPathHasNoBlockers() {
        List<BlockPos> path = List.of(new BlockPos(2, 1, 5), new BlockPos(3, 1, 5), new BlockPos(4, 1, 5));
        assertTrue(RideCheck.findBlockers(new RideableTest.TestGrid(), path, 10).isEmpty());
    }

    @Test
    void stepsAreBlockers() {
        RideableTest.TestGrid g = new RideableTest.TestGrid();
        List<BlockPos> up = List.of(new BlockPos(3, 1, 5), new BlockPos(4, 3, 5));
        var b = RideCheck.findBlockers(g, up, 10);
        assertTrue(b.stream().anyMatch(x -> x.reason() == Reason.CLIMB && x.pos().equals(new BlockPos(4, 3, 5))));
        List<BlockPos> down = List.of(new BlockPos(3, 6, 5), new BlockPos(4, 1, 5));
        var d = RideCheck.findBlockers(g, down, 10);
        assertTrue(d.stream().anyMatch(x -> x.reason() == Reason.DROP && x.pos().equals(new BlockPos(3, 6, 5))));
    }

    @Test
    void unreachableNamesTheStart() {
        var b = RideCheck.unreachable(new BlockPos(1, 2, 3));
        assertEquals(Reason.UNREACHABLE, b.reason());
        assertEquals(new BlockPos(1, 2, 3), b.pos());
    }
}
