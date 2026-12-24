package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Entering and leaving the guard mode, with the server's answers arriving late. */
class GuardSelectionTest {
    private static final UUID ULF = UUID.randomUUID();
    private static final UUID REX = UUID.randomUUID();

    @Test
    void aViewStartsTheModeOnceAndAnotherGuardOnlySwitches() {
        GuardSelection s = new GuardSelection();
        assertNull(s.guard());
        assertTrue(s.onView(ULF));
        assertFalse(s.onView(ULF));
        assertFalse(s.onView(REX));
        assertEquals(REX, s.guard());
        s.onView(null);
        assertNull(s.guard());
        assertTrue(s.onView(ULF));
    }

    @Test
    void leavingIgnoresTheViewsStillOnTheirWay() {
        GuardSelection s = new GuardSelection();
        assertFalse(s.leave(0), "nothing to leave");
        s.onView(ULF);
        assertTrue(s.leave(10));
        assertFalse(s.leave(10), "only one deselect is sent");
        assertFalse(s.onView(ULF));
        assertNull(s.guard());
        s.onView(null);
        assertTrue(s.onView(ULF), "after the confirmation a screen may select it again");
    }

    @Test
    void anotherGuardOrANewClickCountsAtOnce() {
        GuardSelection s = new GuardSelection();
        s.onView(ULF);
        s.leave(10);
        assertTrue(s.onView(REX));
        s.leave(20);
        s.onSelect();
        assertTrue(s.onView(REX));
    }

    @Test
    void anUnconfirmedDeselectIsSentAgain() {
        GuardSelection s = new GuardSelection();
        s.onView(ULF);
        assertFalse(s.resend(100));
        s.leave(100);
        assertFalse(s.resend(119));
        assertTrue(s.resend(120));
        assertFalse(s.resend(121));
        assertTrue(s.resend(140));
        s.onView(null);
        assertFalse(s.resend(200));
    }

    /** The guard mode lies over the drawing mode: starting it drops what was half drawn, ending it brings the mode back. */
    @Test
    void theDrawingModeIsBackAfterTheGuardMode() {
        for (OrdersMode mode : OrdersMode.values()) {
            SelectionState state = new SelectionState();
            GuardSelection s = new GuardSelection();
            state.setMode(mode);
            state.adjustRadius(3);
            state.begin(1, 2, 3);
            if (s.onView(ULF)) state.clearAll();
            assertFalse(state.busy(), mode.name());
            s.onView(REX);
            assertTrue(s.leave(5));
            assertEquals(mode, state.mode());
            assertEquals(SelectionState.DEFAULT_RADIUS + 3, state.radius());
        }
    }
}
