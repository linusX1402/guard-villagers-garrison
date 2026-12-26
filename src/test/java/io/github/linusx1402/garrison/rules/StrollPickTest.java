package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class StrollPickTest {
    @Test void firstRideableWins() {
        assertEquals(3, StrollPick.pick(List.of(1, 3, 5), n -> n >= 3));
    }

    @Test void noneRideableStaysPut() {
        assertNull(StrollPick.pick(List.of(1, 2), n -> false));
    }

    @Test void noCandidates() {
        assertNull(StrollPick.pick(List.<Integer>of(), n -> true));
    }
}
