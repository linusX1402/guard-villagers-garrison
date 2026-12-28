package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.client.screen.ScrollList.Slot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Space left over after the whole rows shows a part of the next row instead of staying empty. */
class ScrollListPartialRowTest {
    /** Rows of 10 px (9 drawn, 1 gap) in a viewport at y 100. */
    private static List<Slot> slots(int count, int h, int offset) {
        List<ScrollList.Row> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) rows.add(ScrollList.Row.dimmed(List.of(), List.of(), false, () -> {}));
        return new ScrollList("l", new HashMap<>(Map.of("l", offset)), 0, 100, 100, h, 10, rows).slots();
    }

    @Test
    void theNextRowIsCutAtTheBottom() {
        assertEquals(List.of(new Slot(0, 100, 9, 0), new Slot(1, 110, 9, 0), new Slot(2, 120, 6, 0)), slots(5, 26, 0));
    }

    @Test
    void atTheEndTheRowAboveIsCutAtTheTop() {
        // 6 px left: 5 px of row 2 (its lower part, 4 px cut) and the gap, then the last two rows flush with the bottom.
        assertEquals(List.of(new Slot(2, 100, 5, 4), new Slot(3, 106, 9, 0), new Slot(4, 116, 9, 0)), slots(5, 26, 9));
    }

    @Test
    void wholeRowsOnlyWhenTheyFillTheListOrAllFit() {
        assertEquals(List.of(new Slot(0, 100, 9, 0), new Slot(1, 110, 9, 0)), slots(5, 20, 0));
        assertEquals(List.of(new Slot(0, 100, 9, 0), new Slot(1, 110, 9, 0)), slots(2, 26, 0));
    }

    @Test
    void aSliverIsNotDrawn() {
        assertEquals(2, slots(5, 23, 0).size());
        assertEquals(2, slots(5, 23, 9).size());
    }
}
