package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A newly selected row is scrolled into view; the player's own scrolling is left alone while the selection stays. */
class ScrollListRevealTest {
    private static List<ScrollList.Row> rows(int count, int selected) {
        List<ScrollList.Row> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) rows.add(ScrollList.Row.dimmed(List.of(), List.of(), i == selected, () -> {}));
        return rows;
    }

    /** 10 rows of 10 px in a 30 px viewport: 3 visible. */
    private static ScrollList list(Map<String, Integer> offsets, int selected) {
        return new ScrollList("l", offsets, 0, 0, 100, 30, 10, rows(10, selected));
    }

    @Test
    void aSelectionBelowTheViewportScrollsDown() {
        Map<String, Integer> offsets = new HashMap<>();
        ScrollList l = list(offsets, 7);
        l.revealSelection();
        assertEquals(5, l.offset());
    }

    @Test
    void aSelectionAboveTheViewportScrollsUp() {
        Map<String, Integer> offsets = new HashMap<>(Map.of("l", 6));
        ScrollList l = list(offsets, 2);
        l.revealSelection();
        assertEquals(2, l.offset());
    }

    @Test
    void aVisibleSelectionStays() {
        Map<String, Integer> offsets = new HashMap<>(Map.of("l", 1));
        ScrollList l = list(offsets, 2);
        l.revealSelection();
        assertEquals(1, l.offset());
    }

    @Test
    void scrollingAwayIsKeptWhileTheSelectionIsUnchanged() {
        Map<String, Integer> offsets = new HashMap<>();
        list(offsets, 7).revealSelection();
        offsets.put("l", 0); // the player scrolls back up
        ScrollList again = list(offsets, 7);
        again.revealSelection();
        assertEquals(0, again.offset());
    }

    @Test
    void noSelectionLeavesTheOffset() {
        Map<String, Integer> offsets = new HashMap<>(Map.of("l", 4));
        ScrollList l = list(offsets, -1);
        l.revealSelection();
        assertEquals(4, l.offset());
    }
}
