package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.Rideable.Kind;
import io.github.linusx1402.garrison.rules.Rideable.Reason;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RideableTest {
    /** A synthetic grid: floor at y=0 for x,z in 0..9, air above, everything outside reads as SOLID, edits on top. */
    static final class TestGrid implements Rideable.Grid {
        final Map<Long, Kind> edits = new HashMap<>();
        Kind outside = Kind.SOLID;

        static long key(int x, int y, int z) {
            return ((long) (x & 0xFFFFF) << 40) | ((long) (y & 0xFFFFF) << 20) | (z & 0xFFFFF);
        }

        TestGrid set(int x, int y, int z, Kind kind) {
            edits.put(key(x, y, z), kind);
            return this;
        }

        TestGrid fill(int x0, int y0, int z0, int x1, int y1, int z1, Kind kind) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, kind);
            return this;
        }

        @Override
        public Kind kind(int x, int y, int z) {
            Kind e = edits.get(key(x, y, z));
            if (e != null) return e;
            if (x < 0 || x > 9 || z < 0 || z > 9) return outside;
            return y == 0 ? Kind.FLOOR : y < 0 ? Kind.SOLID : Kind.AIR;
        }
    }

    private static Optional<Reason> at(Rideable.Grid g, int x, int z) {
        return Rideable.check(g, x, 1, z);
    }

    @Test
    void openFloorIsRideable() {
        assertEquals(Optional.empty(), at(new TestGrid(), 5, 5));
    }

    @Test
    void oneWideCorridorIsNarrow() {
        TestGrid g = new TestGrid().fill(0, 1, 0, 9, 3, 4, Kind.SOLID).fill(0, 1, 6, 9, 3, 9, Kind.SOLID);
        // Free lane is z = 5 only.
        assertEquals(Optional.of(Reason.NARROW), at(g, 5, 5));
    }

    @Test
    void twoWideCorridorIsRideableAlongTheWall() {
        TestGrid g = new TestGrid().fill(0, 1, 0, 9, 3, 3, Kind.SOLID).fill(0, 1, 6, 9, 3, 9, Kind.SOLID);
        // Free lanes z = 4 and 5.
        assertEquals(Optional.empty(), at(g, 5, 4));
        assertEquals(Optional.empty(), at(g, 5, 5));
    }

    @Test
    void ladderInTheFootprintBlocks() {
        TestGrid g = new TestGrid().fill(5, 1, 5, 5, 3, 5, Kind.LADDER);
        Optional<Rideable.Failure> f = Rideable.checkDetailed(g, 5, 1, 5);
        assertEquals(Reason.LADDER, f.orElseThrow().reason());
        assertEquals(5, f.get().x());
        assertEquals(5, f.get().z());
    }

    @Test
    void doorBlocks() {
        TestGrid g = new TestGrid().set(5, 1, 5, Kind.DOOR).set(5, 2, 5, Kind.DOOR);
        assertEquals(Optional.of(Reason.DOOR), at(g, 5, 5));
    }

    @Test
    void ceilingTwoBlocksUpIsLow() {
        TestGrid g = new TestGrid().fill(0, 3, 0, 9, 3, 9, Kind.SOLID);
        // Solid at y+2 (= 3): only two free blocks.
        assertEquals(Optional.of(Reason.LOW_CEILING), at(g, 5, 5));
    }

    @Test
    void ceilingThreeBlocksUpIsFine() {
        TestGrid g = new TestGrid().fill(0, 4, 0, 9, 4, 9, Kind.SOLID);
        assertEquals(Optional.empty(), at(g, 5, 5));
    }

    @Test
    void ceilingInTheLowerLayerIsNarrow() {
        TestGrid g = new TestGrid().fill(0, 2, 0, 9, 2, 9, Kind.SOLID);
        assertEquals(Optional.of(Reason.NARROW), at(g, 5, 5));
    }

    @Test
    void waterOneDeepIsFineTwoDeepIsNot() {
        TestGrid shallow = new TestGrid().fill(0, 1, 0, 9, 1, 9, Kind.WATER);
        assertEquals(Optional.empty(), at(shallow, 5, 5));
        TestGrid deep = new TestGrid().fill(0, 1, 0, 9, 2, 9, Kind.WATER);
        assertEquals(Optional.of(Reason.DEEP_WATER), at(deep, 5, 5));
    }

    @Test
    void waterInsteadOfFloorIsDeep() {
        TestGrid g = new TestGrid().fill(0, 0, 0, 9, 0, 9, Kind.WATER);
        assertEquals(Optional.of(Reason.DEEP_WATER), at(g, 5, 5));
    }

    @Test
    void missingFloorIsNarrow() {
        TestGrid g = new TestGrid().fill(0, 0, 0, 9, 0, 9, Kind.AIR).fill(0, 0, 0, 0, 0, 0, Kind.FLOOR);
        assertEquals(Optional.of(Reason.NARROW), at(g, 5, 5));
    }

    @Test
    void unloadedWins() {
        TestGrid g = new TestGrid().set(5, 2, 5, Kind.UNLOADED).set(4, 1, 4, Kind.LADDER);
        assertEquals(Optional.of(Reason.UNLOADED), at(g, 5, 5));
    }

    @Test
    void severalFailingFootprintsReportTheLatestReason() {
        // Footprints around (5,5): wall in the first (narrow), ladders in two, a door in the last. Narrow is latest.
        TestGrid g = new TestGrid().fill(4, 1, 4, 4, 3, 4, Kind.SOLID).fill(6, 1, 4, 6, 3, 4, Kind.LADDER)
                .fill(4, 1, 6, 4, 3, 6, Kind.LADDER).fill(6, 1, 6, 6, 3, 6, Kind.DOOR);
        assertEquals(Optional.of(Reason.NARROW), at(g, 5, 5));
    }

    @Test
    void stepRules() {
        assertTrue(Rideable.step(1).isEmpty());
        assertEquals(Optional.of(Reason.CLIMB), Rideable.step(2));
        assertTrue(Rideable.step(-3).isEmpty());
        assertEquals(Optional.of(Reason.DROP), Rideable.step(-4));
        assertTrue(Rideable.step(0).isEmpty());
    }

    @Test
    void reasonKeysAreLowerCase() {
        assertEquals("low_ceiling", Reason.LOW_CEILING.key());
        assertEquals("deep_water", Reason.DEEP_WATER.key());
        assertEquals("unreachable", Reason.UNREACHABLE.key());
    }

    /** A 2-wide lane (columns x=4 and x=5) with solid walls either side, so every footprint contains both columns. */
    private static TestGrid lane() {
        return new TestGrid().fill(0, 1, 0, 3, 3, 9, Kind.SOLID).fill(6, 1, 0, 9, 3, 9, Kind.SOLID);
    }

    @Test
    void slopeOfOneBlockIsRideable() {
        TestGrid g = lane().fill(5, 1, 0, 5, 1, 9, Kind.FLOOR);
        assertEquals(Optional.empty(), at(g, 4, 5));
        assertEquals(Optional.empty(), at(g, 5, 5));
    }

    @Test
    void diagonalStepIsRideable() {
        // Only the corner column of the footprint is one block higher.
        TestGrid g = new TestGrid().set(6, 1, 6, Kind.FLOOR);
        assertEquals(Optional.empty(), at(g, 6, 5));
    }

    @Test
    void twoHighLedgeStaysRefused() {
        TestGrid g = lane().fill(5, 1, 0, 5, 2, 9, Kind.FLOOR);
        assertEquals(Optional.of(Reason.NARROW), at(g, 4, 5));
    }

    @Test
    void floorTwoLowerInOneColumnIsRefused() {
        TestGrid g = lane().fill(5, 1, 0, 5, 1, 9, Kind.FLOOR).set(4, 0, 5, Kind.AIR).set(4, -1, 5, Kind.FLOOR);
        assertEquals(Optional.of(Reason.NARROW), at(g, 4, 5));
    }

    @Test
    void lowCeilingAboveTheHigherSideBlocks() {
        // Floor one block higher on x=5: the head cells start at y=2, so a ceiling at y=4 is too low (it would be fine from y=1).
        TestGrid g = lane().fill(5, 1, 0, 5, 1, 9, Kind.FLOOR).set(5, 4, 5, Kind.SOLID);
        assertTrue(at(g, 4, 5).isPresent());
        assertEquals(Optional.empty(), at(lane().set(5, 4, 5, Kind.SOLID), 4, 5));
    }

    @Test
    void threeHighGapPassesAHorseButNotACamel() {
        TestGrid g = new TestGrid().fill(0, 4, 0, 9, 4, 9, Kind.SOLID);
        assertEquals(Optional.empty(), Rideable.check(g, 5, 1, 5));
        assertEquals(Optional.of(Reason.LOW_CEILING), Rideable.check(g, 5, 1, 5, 4));
    }

    @Test
    void aBlockAtTheThirdCellIsALowCeilingForACamelToo() {
        TestGrid g = new TestGrid().fill(0, 3, 0, 9, 4, 9, Kind.SOLID);
        assertEquals(Optional.of(Reason.LOW_CEILING), Rideable.check(g, 5, 1, 5, 4));
    }

    @Test
    void aWallStaysNarrowForACamel() {
        TestGrid g = new TestGrid().fill(0, 1, 0, 9, 4, 9, Kind.SOLID);
        assertEquals(Optional.of(Reason.NARROW), Rideable.check(g, 5, 1, 5, 4));
    }
}
