package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RouteMathTest {
    private static final Optional<Integer> NONE = Optional.empty();

    private static List<String> letters(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(String.valueOf((char) ('A' + i)));
        return out;
    }

    /** The letters a guard visits in one round. */
    private static String walk(RouteMath.Result<String> r) {
        StringBuilder sb = new StringBuilder();
        for (int i : RouteMath.cycle(r.points().size(), r.join())) sb.append(r.points().get(i));
        return sb.toString();
    }

    @Test
    void cycleShapes() {
        assertArrayEquals(new int[] {0, 1, 2, 3, 4, 5}, RouteMath.cycle(6, NONE));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4, 5}, RouteMath.cycle(6, Optional.of(0)));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4, 5, 2, 1}, RouteMath.cycle(6, Optional.of(2)));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4, 5, 4, 3, 2, 1}, RouteMath.cycle(6, Optional.of(5)));
        assertArrayEquals(new int[] {0, 1}, RouteMath.cycle(2, Optional.of(1)));
        assertArrayEquals(new int[] {0}, RouteMath.cycle(1, Optional.of(0)));
        assertArrayEquals(new int[] {}, RouteMath.cycle(0, NONE));
    }

    @Test
    void joinWalkMatchesTheExample() {
        assertEquals("ABCDEFCB", walk(new RouteMath.Result<>(letters(6), Optional.of(2))));
        assertEquals("ABCDEFEDCB", walk(new RouteMath.Result<>(letters(6), Optional.of(5))));
    }

    @Test
    void insertAfterShiftsTheJoin() {
        var r = RouteMath.insertAfter(letters(4), Optional.of(2), 0, "X");
        assertEquals(List.of("A", "X", "B", "C", "D"), r.points());
        assertEquals(Optional.of(3), r.join());
        r = RouteMath.insertAfter(letters(4), Optional.of(2), 2, "X");
        assertEquals(List.of("A", "B", "C", "X", "D"), r.points());
        assertEquals(Optional.of(2), r.join());
        r = RouteMath.insertAfter(letters(3), NONE, 2, "X");
        assertEquals(List.of("A", "B", "C", "X"), r.points());
        assertEquals(NONE, r.join());
        assertEquals(List.of("X", "A"), RouteMath.insertAfter(letters(1), NONE, -1, "X").points());
    }

    @Test
    void removeAroundTheJoin() {
        // join at C (2): removing B (before it) shifts it, removing E (after it) keeps it
        var r = RouteMath.remove(letters(6), Optional.of(2), 1);
        assertEquals(List.of("A", "C", "D", "E", "F"), r.points());
        assertEquals(Optional.of(1), r.join());
        r = RouteMath.remove(letters(6), Optional.of(2), 4);
        assertEquals(List.of("A", "B", "C", "D", "F"), r.points());
        assertEquals(Optional.of(2), r.join());
        r = RouteMath.remove(letters(4), NONE, 1);
        assertEquals(List.of("A", "C", "D"), r.points());
        assertEquals(NONE, r.join());
    }

    @Test
    void removingTheJoinInTheMiddleAppendsACopy() {
        var r = RouteMath.remove(letters(6), Optional.of(2), 2);
        assertEquals(List.of("A", "B", "D", "E", "F", "C"), r.points());
        assertEquals(Optional.of(5), r.join());
        assertEquals("ABDEFCFEDB", walk(r));
    }

    @Test
    void removingTheJoinWhenItIsTheLastPointJoinsTheNewLast() {
        var r = RouteMath.remove(letters(4), Optional.of(3), 3);
        assertEquals(List.of("A", "B", "C"), r.points());
        assertEquals(Optional.of(2), r.join());
        assertEquals("ABCB", walk(r));
    }

    @Test
    void shrinkingToOnePointDropsTheJoin() {
        var r = RouteMath.remove(letters(2), Optional.of(1), 0);
        assertEquals(List.of("B"), r.points());
        assertEquals(NONE, r.join());
        r = RouteMath.remove(letters(2), Optional.of(1), 1);
        assertEquals(List.of("A"), r.points());
        assertEquals(NONE, r.join());
    }

    @Test
    void finishSetsTheJoinAndIgnoresBadIndexes() {
        assertEquals(Optional.of(2), RouteMath.finish(letters(6), NONE, 2).join());
        assertEquals(Optional.of(1), RouteMath.finish(letters(6), Optional.of(1), 9).join());
        assertEquals(NONE, RouteMath.finish(letters(6), NONE, -1).join());
    }
}
