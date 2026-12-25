package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaceHoldingTest {
    private static final UUID POST = UUID.randomUUID();
    private static final UUID ROUTE = UUID.randomUUID();

    @Test
    void anExistingPostOrRouteIsHeld() {
        assertTrue(PlaceHolding.holds(Optional.of(POST), Optional.empty(), Set.of(POST)::contains, id -> false));
        assertTrue(PlaceHolding.holds(Optional.empty(), Optional.of(ROUTE), id -> false, Set.of(ROUTE)::contains));
    }

    @Test
    void aGonePlaceOrNoneHoldsNothing() {
        assertFalse(PlaceHolding.holds(Optional.of(POST), Optional.of(ROUTE), id -> false, id -> false));
        assertFalse(PlaceHolding.holds(Optional.empty(), Optional.empty(), id -> true, id -> true));
    }
}
