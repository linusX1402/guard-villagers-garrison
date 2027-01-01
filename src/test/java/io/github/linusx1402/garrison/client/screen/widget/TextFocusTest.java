package io.github.linusx1402.garrison.client.screen.widget;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class TextFocusTest {
    @Test
    void findsTheFieldByNameWhateverStandsBeforeIt() {
        assertEquals(1, TextFocus.indexOf(List.of("Rename", "Search"), "Search", 0));
        assertEquals(0, TextFocus.indexOf(List.of("Search"), "Search", 0));
        assertEquals(-1, TextFocus.indexOf(List.of("Rename"), "Search", 0));
    }

    @Test
    void tellsFieldsWithTheSameNameApart() {
        List<String> names = List.of("Player", "Search", "Player");
        assertEquals(0, TextFocus.nthOf(names, 0));
        assertEquals(1, TextFocus.nthOf(names, 2));
        assertEquals(2, TextFocus.indexOf(names, "Player", 1));
        assertEquals(-1, TextFocus.indexOf(names, "Player", 2));
    }
}
