package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MultiSelectionTest {
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    @Test
    void plainClickSelectsOneAndClearsTheRest() {
        MultiSelection s = new MultiSelection();
        s.click(A, false);
        s.click(B, true);
        assertTrue(s.isMulti());
        s.click(C, false);
        assertFalse(s.isMulti());
        assertEquals(C, s.focus());
        assertEquals(Set.of(C), s.ids());
    }

    @Test
    void firstShiftClickKeepsTheFocusedRow() {
        MultiSelection s = new MultiSelection();
        s.click(A, false);
        s.click(B, true);
        assertEquals(List.of(A, B), List.copyOf(s.ids()));
        assertEquals(B, s.focus());
        s.click(C, true);
        assertEquals(3, s.ids().size());
    }

    @Test
    void shiftClickWithNothingSelectedSelectsOne() {
        MultiSelection s = new MultiSelection();
        s.click(A, true);
        assertFalse(s.isMulti());
        assertEquals(A, s.focus());
    }

    @Test
    void shiftClickTogglesOffAndFallsBackToSingle() {
        MultiSelection s = new MultiSelection();
        s.click(A, false);
        s.click(B, true);
        s.click(B, true);
        assertFalse(s.isMulti());
        assertEquals(A, s.focus());
    }

    @Test
    void refreshDropsVanishedIds() {
        MultiSelection s = new MultiSelection();
        s.click(A, false);
        s.click(B, true);
        s.click(C, true);
        s.retain(Set.of(A, C));
        assertTrue(s.isMulti());
        assertTrue(s.contains(C));
        assertFalse(s.contains(B));
        s.retain(Set.of(A));
        assertFalse(s.isMulti());
        assertEquals(A, s.focus());
        s.retain(Set.of());
        assertNull(s.focus());
    }

    @Test
    void collapseKeepsOnlyTheFocus() {
        MultiSelection s = new MultiSelection();
        s.click(A, false);
        s.click(B, true);
        s.collapse();
        assertFalse(s.isMulti());
        assertEquals(B, s.focus());
    }

    @Test
    void plainClickOnAPairFocusesTheFrontRiderAndKeepsAFocusedOne() {
        MultiSelection s = new MultiSelection();
        s.clickGroup(List.of(A, B), false);
        assertEquals(A, s.focus());
        assertEquals(Set.of(A), s.ids());
        s.click(B, false); // the rider switch
        s.clickGroup(List.of(A, B), false);
        assertEquals(B, s.focus());
    }

    @Test
    void shiftClickOnAPairSelectsBothRidersAndCountsTwoGuards() {
        MultiSelection s = new MultiSelection();
        s.click(C, false);
        s.clickGroup(List.of(A, B), true);
        assertTrue(s.isMulti());
        assertEquals(Set.of(C, A, B), s.ids());
        s.clickGroup(List.of(A, B), true);
        assertEquals(Set.of(C), s.ids());
        assertFalse(s.isMulti());
    }

    @Test
    void shiftClickOnAPairAloneGivesTwoSelectedAndAnotherClickRemovesBoth() {
        MultiSelection s = new MultiSelection();
        s.clickGroup(List.of(A, B), true);
        assertTrue(s.isMulti());
        assertEquals(2, s.ids().size());
        s.clickGroup(List.of(A, B), true);
        assertTrue(s.ids().isEmpty());
        assertNull(s.focus());
    }

    @Test
    void shiftClickOnAHalfSelectedPairSelectsTheRest() {
        MultiSelection s = new MultiSelection();
        s.click(A, false);
        s.clickGroup(List.of(A, B), true);
        assertEquals(Set.of(A, B), s.ids());
    }
}
