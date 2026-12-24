package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GuardSelectionTest {
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    @Test
    void plainClickSelectsOneAndClearsTheRest() {
        GuardSelection s = new GuardSelection();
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
        GuardSelection s = new GuardSelection();
        s.click(A, false);
        s.click(B, true);
        assertEquals(List.of(A, B), List.copyOf(s.ids()));
        assertEquals(B, s.focus());
        s.click(C, true);
        assertEquals(3, s.ids().size());
    }

    @Test
    void shiftClickWithNothingSelectedSelectsOne() {
        GuardSelection s = new GuardSelection();
        s.click(A, true);
        assertFalse(s.isMulti());
        assertEquals(A, s.focus());
    }

    @Test
    void shiftClickTogglesOffAndFallsBackToSingle() {
        GuardSelection s = new GuardSelection();
        s.click(A, false);
        s.click(B, true);
        s.click(B, true);
        assertFalse(s.isMulti());
        assertEquals(A, s.focus());
    }

    @Test
    void refreshDropsVanishedIds() {
        GuardSelection s = new GuardSelection();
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
        GuardSelection s = new GuardSelection();
        s.click(A, false);
        s.click(B, true);
        s.collapse();
        assertFalse(s.isMulti());
        assertEquals(B, s.focus());
    }
}
