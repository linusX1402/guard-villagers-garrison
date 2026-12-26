package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.network.RideBlockersPayload;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RideBlockersStateTest {
    private static final UUID T = UUID.randomUUID();
    private static final UUID S = UUID.randomUUID();
    private static final long DUR = 600;

    private static RideBlockersPayload cells(UUID shape) {
        return new RideBlockersPayload(T, shape, List.of(new RideBlockersPayload.BlockerCell(new BlockPos(1, 2, 3), Rideable.Reason.LADDER)));
    }

    private static RideBlockersPayload empty(UUID shape) {
        return new RideBlockersPayload(T, shape, List.of());
    }

    @Test
    void screenOrderDataWaitsForTheButton() {
        var s = new RideBlockersState();
        s.accept(cells(S), "a", 100, DUR);
        assertFalse(s.active(100, "a"));
        assertEquals(RideBlockersState.Button.SHOW, s.button(100));
        assertTrue(s.toggle(100, DUR));
        assertTrue(s.active(101, "a"));
        assertEquals(RideBlockersState.Button.HIDE, s.button(101));
        assertFalse(s.toggle(102, DUR));
        assertFalse(s.active(102, "a"));
        assertNotNull(s.data(102));
    }

    @Test
    void expectedPayloadShowsItself() {
        var s = new RideBlockersState();
        s.expectShow(100);
        s.accept(cells(S), "a", 105, DUR);
        assertTrue(s.active(105, "a"));
        var late = new RideBlockersState();
        late.expectShow(100);
        late.accept(cells(S), "a", 100 + RideBlockersState.EXPECT_TICKS + 1, DUR);
        assertFalse(late.active(300, "a"));
    }

    @Test
    void expiresAfterTheDurationAndSwitchingOnRestartsIt() {
        var s = new RideBlockersState();
        s.expectShow(0);
        s.accept(cells(S), "a", 0, DUR);
        assertTrue(s.active(DUR - 1, "a"));
        assertFalse(s.active(DUR, "a"));
        assertNull(s.data(DUR));
        assertEquals(RideBlockersState.Button.NONE, s.button(DUR));
        assertFalse(s.toggle(DUR, DUR));

        s.accept(cells(S), "a", 1000, DUR);
        assertTrue(s.toggle(1500, DUR));
        assertTrue(s.active(1500 + DUR - 1, "a"));
        assertFalse(s.active(1500 + DUR, "a"));
    }

    @Test
    void newPayloadReplacesAndRestartsTheTimer() {
        var s = new RideBlockersState();
        s.accept(cells(S), "a", 0, DUR);
        UUID other = UUID.randomUUID();
        s.accept(cells(other), "a", 500, DUR);
        assertEquals(other, s.data(DUR + 1).shape());
    }

    @Test
    void emptyPayloadClearsOnlyItsOwnShape() {
        var s = new RideBlockersState();
        s.accept(cells(S), "a", 0, DUR);
        s.accept(empty(UUID.randomUUID()), "a", 1, DUR);
        assertNotNull(s.data(2));
        s.accept(empty(S), "a", 3, DUR);
        assertNull(s.data(4));
    }

    @Test
    void leavingTheDimensionAndClearDropTheData() {
        var s = new RideBlockersState();
        s.expectShow(0);
        s.accept(cells(S), "a", 0, DUR);
        assertFalse(s.active(1, "b"));
        assertNull(s.data(1));
        s.accept(cells(S), "a", 2, DUR);
        s.clear();
        assertNull(s.data(3));
        assertNull(s.territory());
    }
}
