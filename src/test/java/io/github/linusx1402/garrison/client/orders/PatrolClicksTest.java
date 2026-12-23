package io.github.linusx1402.garrison.client.orders;

import static io.github.linusx1402.garrison.client.orders.PatrolClicks.Kind.*;
import static io.github.linusx1402.garrison.client.orders.PatrolClicks.decide;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Every row of the route click table. Arguments: mode, sneaking, aimedPoint, aimedSelected, hasSelection, guardPending, aimedFreeSpot. */
class PatrolClicksTest {
    private static final OrdersMode P = OrdersMode.PATROL;
    private static final OrdersMode R = OrdersMode.REMOVE;

    @Test
    void patrolFreeBlockWithoutSelectionStartsARoute() {
        assertEquals(START_ROUTE, decide(P, false, false, false, false, false, true));
    }

    @Test
    void patrolFreeBlockWithSelectionInsertsAfterIt() {
        assertEquals(INSERT, decide(P, false, false, false, true, false, true));
    }

    @Test
    void patrolPointSelectsAndTheSamePointDeselects() {
        assertEquals(SELECT, decide(P, false, true, false, false, false, false));
        assertEquals(SELECT, decide(P, false, true, false, true, false, false));
        assertEquals(DESELECT, decide(P, false, true, true, true, false, false));
    }

    @Test
    void patrolSneakOnPointFinishesWithOrWithoutSelection() {
        assertEquals(FINISH, decide(P, true, true, false, false, false, false));
        assertEquals(FINISH, decide(P, true, true, true, true, false, false));
    }

    @Test
    void patrolSneakOnFreeBlockOnlyClears() {
        assertEquals(CLEAR, decide(P, true, false, false, false, false, true));
        assertEquals(CLEAR, decide(P, true, false, false, true, false, true));
        assertEquals(CLEAR, decide(P, true, false, false, false, true, false));
    }

    @Test
    void patrolNothingAimedIsLeftToTheCaller() {
        assertEquals(OTHER, decide(P, false, false, false, false, false, false));
    }

    @Test
    void removePlainClickOnPointRemovesThePoint() {
        assertEquals(REMOVE_POINT, decide(R, false, true, false, false, false, false));
    }

    @Test
    void removeSneakClickOnPointRemovesTheRoute() {
        assertEquals(REMOVE_ROUTE, decide(R, true, true, false, false, false, false));
    }

    @Test
    void removeOnPostsAndAreasStaysWithTheCaller() {
        assertEquals(OTHER, decide(R, false, false, false, false, false, false));
        assertEquals(CLEAR, decide(R, true, false, false, false, false, false));
    }

    @Test
    void rememberedGuardTurnsAPointClickIntoAnAssignmentInEveryMode() {
        for (OrdersMode mode : OrdersMode.values()) {
            assertEquals(ASSIGN, decide(mode, false, true, false, false, true, false), mode.name());
            assertEquals(ASSIGN, decide(mode, false, true, true, true, true, false), mode.name());
        }
    }

    @Test
    void sneakStillFinishesOrClearsWithAGuardWaiting() {
        assertEquals(FINISH, decide(P, true, true, false, false, true, false));
        assertEquals(CLEAR, decide(P, true, false, false, false, true, true));
    }

    @Test
    void otherModesOnlyClearWhenSneaking() {
        for (OrdersMode mode : new OrdersMode[] {OrdersMode.RECTANGLE, OrdersMode.CIRCLE, OrdersMode.POST}) {
            assertEquals(OTHER, decide(mode, false, false, false, false, false, false), mode.name());
            assertEquals(OTHER, decide(mode, false, true, false, false, false, false), mode.name());
            assertEquals(CLEAR, decide(mode, true, true, false, false, false, false), mode.name());
        }
    }
}
