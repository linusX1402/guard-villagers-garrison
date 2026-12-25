package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BoardGuardSectionsTest {
    private static final Map<String, GuardKind> KINDS = Map.of(
            "v1", GuardKind.VILLAGE, "v2", GuardKind.VILLAGE, "o1", GuardKind.SETTLEMENT_OWNED,
            "p1", GuardKind.PERSONAL, "p2", GuardKind.PERSONAL, "p3", GuardKind.PERSONAL, "s1", GuardKind.STRAY);

    private static BoardGuardSections.Split<String> split(List<String> in, Set<String> controllable) {
        return BoardGuardSections.split(in, KINDS::get, controllable::contains);
    }

    @Test
    void sectionsHoldTheirKindsAndStraysHaveTheirOwn() {
        var split = split(List.of("s1", "v1", "p1", "o1", "p2"), Set.of("v1", "o1", "p1", "p2"));
        assertEquals(List.of("v1", "o1"), split.settlement());
        assertEquals(List.of("p1", "p2"), split.personal());
        assertEquals(List.of("s1"), split.strays());
        assertEquals(1, split.strayCount());
        assertEquals(2, split.personalCount(), "strays are not counted");
    }

    @Test
    void controllableGuardsComeFirstAndKeepTheServerOrder() {
        var split = split(List.of("v1", "v2", "o1", "p3", "p1", "p2"), Set.of("o1", "p2", "p1"));
        assertEquals(List.of("o1", "v1", "v2"), split.settlement());
        assertEquals(List.of("p1", "p2", "p3"), split.personal());
    }

    @Test
    void aStrayNeverMixesIntoThePersonalSection() {
        var split = split(List.of("s1", "p1", "p2"), Set.of("p2"));
        assertEquals(List.of("p2", "p1"), split.personal());
        assertEquals(List.of("s1"), split.strays());
    }

    @Test
    void emptyInputGivesEmptySections() {
        var split = split(List.of(), Set.of());
        assertTrue(split.settlement().isEmpty() && split.personal().isEmpty());
        assertEquals(0, split.personalCount());
        assertTrue(split.strays().isEmpty());
        assertEquals(0, split.strayCount());
    }

    @Test
    void controllableFirstIsStable() {
        assertEquals(List.of("b", "d", "a", "c"), BoardGuardSections.controllableFirst(List.of("a", "b", "c", "d"), Set.of("b", "d")::contains));
    }

    @Test
    void renameOfAGeneratedNameUnchangedIsNoChange() {
        assertTrue(BoardGuardSections.renameIsNoChange("Oakfield", "Oakfield", false));
        assertFalse(BoardGuardSections.renameIsNoChange("Oakfield", "Oakfield", true), "a custom name resent is harmless");
        assertFalse(BoardGuardSections.renameIsNoChange("", "Oakfield", false), "clearing asks for the automatic name");
        assertFalse(BoardGuardSections.renameIsNoChange("Oakfield II", "Oakfield", false));
    }

    @Test
    void fittingKeepsTheCountWhenSpaceIsShort() {
        java.util.function.ToIntFunction<String> width = String::length;
        assertEquals("Settlement guards (4/32)", BoardGuardSections.fitting(width, 30, "Settlement guards (4/32)", "Settlement (4/32)", "4/32"));
        assertEquals("Settlement (4/32)", BoardGuardSections.fitting(width, 20, "Settlement guards (4/32)", "Settlement (4/32)", "4/32"));
        assertEquals("4/32", BoardGuardSections.fitting(width, 8, "Settlement guards (4/32)", "Settlement (4/32)", "4/32"));
    }
}
