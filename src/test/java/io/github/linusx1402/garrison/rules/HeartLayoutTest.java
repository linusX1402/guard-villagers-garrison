package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.rules.HeartLayout.Cell;
import io.github.linusx1402.garrison.rules.HeartLayout.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;

class HeartLayoutTest {
    private static long count(List<Cell> cells, Kind kind) {
        return cells.stream().filter(c -> c.kind() == kind).count();
    }

    @Test
    void fullHealthIsTenFullHearts() {
        List<Cell> c = HeartLayout.compute(20, 20, 0);
        assertEquals(10, c.size());
        assertEquals(10, count(c, Kind.FULL));
        assertEquals(1, HeartLayout.rows(20, 20, 0));
    }

    @Test
    void leftoverHealthRoundsUpToAHalfHeart() {
        List<Cell> c = HeartLayout.compute(18.5f, 20, 0);
        assertEquals(9, count(c, Kind.FULL));
        assertEquals(1, count(c, Kind.HALF));
        assertEquals(Kind.HALF, c.get(9).kind());
    }

    @Test
    void thirtyHealthIsFifteenHeartsOverTwoRows() {
        List<Cell> c = HeartLayout.compute(30, 30, 0);
        assertEquals(15, c.size());
        assertEquals(2, HeartLayout.rows(30, 30, 0));
        assertEquals(new Cell(0, 1, Kind.FULL), c.get(10));
    }

    @Test
    void absorptionFollowsTheRedHeartsInOrder() {
        List<Cell> c = HeartLayout.compute(20, 20, 4);
        assertEquals(12, c.size());
        assertEquals(new Cell(0, 1, Kind.ABS_FULL), c.get(10));
        assertEquals(new Cell(1, 1, Kind.ABS_FULL), c.get(11));
        List<Cell> shared = HeartLayout.compute(10, 10, 3);
        assertEquals(Kind.ABS_FULL, shared.get(5).kind());
        assertEquals(Kind.ABS_HALF, shared.get(6).kind());
        assertEquals(new Cell(5, 0, Kind.ABS_FULL), shared.get(5));
    }

    @Test
    void zeroHealthIsAllEmpty() {
        List<Cell> c = HeartLayout.compute(0, 20, 0);
        assertEquals(10, count(c, Kind.EMPTY));
    }

    @Test
    void absorptionWithoutMissingHealthAndWithMissingHealth() {
        List<Cell> c = HeartLayout.compute(10, 20, 2);
        assertEquals(5, count(c, Kind.FULL));
        assertEquals(5, count(c, Kind.EMPTY));
        assertEquals(Kind.ABS_FULL, c.get(10).kind());
    }

    @Test
    void healthAboveMaxIsCapped() {
        assertEquals(10, count(HeartLayout.compute(50, 20, 0), Kind.FULL));
    }

    @Test
    void zeroNaNAndNegativeMaxGiveNoHearts() {
        assertEquals(0, HeartLayout.compute(5, 0, 0).size());
        assertEquals(0, HeartLayout.compute(5, Float.NaN, 0).size());
        assertEquals(0, HeartLayout.compute(Float.NaN, -3, Float.NaN).size());
        assertEquals(0, HeartLayout.rows(5, 0, 0));
    }

    @Test
    void nanHealthOrAbsorptionIsTreatedAsZero() {
        List<Cell> c = HeartLayout.compute(Float.NaN, 20, Float.NaN);
        assertEquals(10, count(c, Kind.EMPTY));
        assertEquals(10, c.size());
    }

    @Test
    void hugeValuesAreCappedToMaxRows() {
        assertEquals(HeartLayout.MAX_ROWS, HeartLayout.rows(1e9f, 1e9f, 1e9f));
        assertEquals(HeartLayout.MAX_ROWS * 10, HeartLayout.compute(1e9f, 1e9f, 0).size());
        assertEquals(HeartLayout.MAX_ROWS, HeartLayout.rows(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY));
        assertEquals(HeartLayout.MAX_ROWS, HeartLayout.rows(20, 20, 1e9f));
    }

    @Test
    void narrowPanelsUseFewerColumns() {
        List<Cell> c = HeartLayout.compute(20, 20, 0, 4);
        assertEquals(10, c.size());
        assertEquals(3, HeartLayout.rows(20, 20, 0, 4));
        assertEquals(new Cell(1, 2, Kind.FULL), c.get(9));
        // columns below 1 count as 1, so the row cap applies
        assertEquals(HeartLayout.MAX_ROWS, HeartLayout.compute(20, 20, 0, 0).size());
        assertEquals(HeartLayout.MAX_ROWS, HeartLayout.rows(20, 20, 0, 0));
    }
}
