package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.RectArea;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SelectionStateTest {
    private static final UUID T1 = UUID.randomUUID();
    private static final UUID T2 = UUID.randomUUID();

    private static SelectionState.Context ctx(UUID territory, String dim, int slot) {
        return new SelectionState.Context(territory, dim, slot, false);
    }

    @Test
    void modesCycleBothWaysAndWrap() {
        SelectionState s = new SelectionState();
        assertEquals(OrdersMode.RECTANGLE, s.mode());
        s.cycleMode(1);
        assertEquals(OrdersMode.CIRCLE, s.mode());
        s.cycleMode(-2);
        assertEquals(OrdersMode.REMOVE, s.mode());
        s.cycleMode(1);
        assertEquals(OrdersMode.RECTANGLE, s.mode());
    }

    @Test
    void changingModeCancelsPendingButSameModeDoesNot() {
        SelectionState s = new SelectionState();
        assertTrue(s.begin(1, 64, 1));
        s.setMode(OrdersMode.RECTANGLE);
        assertTrue(s.pending());
        s.cycleMode(1);
        assertFalse(s.pending());
    }

    @Test
    void onlyAreaModesBeginAndOnlyOnce() {
        SelectionState s = new SelectionState();
        s.setMode(OrdersMode.POST);
        assertFalse(s.begin(0, 0, 0));
        s.setMode(OrdersMode.CIRCLE);
        assertTrue(s.begin(5, 70, 5));
        assertFalse(s.begin(9, 9, 9));
        assertEquals(5, s.anchorX());
    }

    @Test
    void radiusStaysWithinOneAndSixtyFour() {
        SelectionState s = new SelectionState();
        s.adjustRadius(-1000);
        assertEquals(1, s.radius());
        s.adjustRadius(1000);
        assertEquals(64, s.radius());
        s.adjustRadius(-1);
        assertEquals(63, s.radius());
    }

    @Test
    void defaultHeightIsTwoBelowSixAbove() {
        SelectionState s = new SelectionState();
        RectArea r = s.rect(0, 64, 0, 3, 70, 3);
        assertEquals(62, r.minY());
        assertEquals(76, r.maxY());
        CircleArea c = s.circle(0, 64, 0);
        assertEquals(62, c.minY());
        assertEquals(70, c.maxY());
    }

    @Test
    void heightKeyMovesTopAndSneakMovesBottom() {
        SelectionState s = new SelectionState();
        s.adjustHeight(3, false);
        assertEquals(9, s.above());
        assertEquals(2, s.below());
        s.adjustHeight(1, true); // scrolling up lifts the bottom edge, so the margin below shrinks
        assertEquals(1, s.below());
        RectArea r = s.rect(0, 64, 0, 1, 64, 1);
        assertEquals(63, r.minY());
        assertEquals(73, r.maxY());
    }

    @Test
    void heightMarginsAreClamped() {
        SelectionState s = new SelectionState();
        s.adjustHeight(100_000, false);
        s.adjustHeight(-100_000, true);
        assertEquals(SelectionState.MAX_MARGIN, s.above());
        assertEquals(SelectionState.MAX_MARGIN, s.below());
        s.adjustHeight(-100_000, false);
        s.adjustHeight(100_000, true);
        assertEquals(0, s.above()); // never below the selected blocks
        assertEquals(0, s.below());
    }

    @Test
    void cornersAreNormalisedInAnyOrder() {
        SelectionState s = new SelectionState();
        RectArea a = s.rect(10, 70, -4, -3, 64, 8);
        RectArea b = s.rect(-3, 64, 8, 10, 70, -4);
        assertEquals(a, b);
        assertEquals(-3, a.minX());
        assertEquals(10, a.maxX());
        assertEquals(-4, a.minZ());
        assertEquals(8, a.maxZ());
        assertEquals(62, a.minY()); // lowest selected block minus 2
        assertEquals(76, a.maxY()); // highest selected block plus 6
    }

    @Test
    void areaAtIsACursorBeforeTheFirstClickAndSpansTheAnchorAfter() {
        SelectionState s = new SelectionState();
        RectArea cursor = (RectArea) s.areaAt(4, 64, 4);
        assertEquals(1, cursor.sizeX());
        assertEquals(1, cursor.sizeZ());
        s.begin(0, 64, 0);
        RectArea r = (RectArea) s.areaAt(4, 65, 6);
        assertEquals(5, r.sizeX());
        assertEquals(7, r.sizeZ());
        s.setMode(OrdersMode.CIRCLE);
        s.begin(10, 64, 10);
        s.adjustRadius(4);
        CircleArea c = (CircleArea) s.areaAt(99, 99, 99); // target is irrelevant once the centre is set
        assertEquals(10, c.centerX());
        assertEquals(12, c.radius());
        s.setMode(OrdersMode.POST);
        assertNull(s.areaAt(0, 0, 0));
    }

    @Test
    void contextChangesCancelPending() {
        SelectionState s = new SelectionState();
        assertFalse(s.updateContext(ctx(T1, "overworld", 0)));
        s.begin(0, 64, 0);
        assertFalse(s.updateContext(ctx(T1, "overworld", 0)));
        assertTrue(s.pending());
        assertTrue(s.updateContext(ctx(T2, "overworld", 0))); // territory
        assertFalse(s.pending());
        s.begin(0, 64, 0);
        assertTrue(s.updateContext(ctx(T2, "the_nether", 0))); // dimension
        s.begin(0, 64, 0);
        assertTrue(s.updateContext(ctx(T2, "the_nether", 3))); // item or slot
        s.begin(0, 64, 0);
        assertTrue(s.updateContext(null)); // orders scroll put away, no rank or no territory
        assertFalse(s.pending());
    }

    @Test
    void losingTheContextWithoutAPendingSelectionReportsNothing() {
        SelectionState s = new SelectionState();
        s.updateContext(ctx(T1, "overworld", 0));
        assertFalse(s.updateContext(null));
    }

    @Test
    void cancelReportsWhetherThereWasAnything() {
        SelectionState s = new SelectionState();
        assertFalse(s.cancel());
        s.begin(0, 0, 0);
        assertTrue(s.cancel());
        assertFalse(s.cancel());
    }

    @Test
    void routePointSelectsAndDeselects() {
        SelectionState s = new SelectionState();
        UUID route = UUID.randomUUID();
        assertFalse(s.hasRouteSelection());
        s.selectPoint(route, 3, 64, -5);
        assertTrue(s.hasRouteSelection());
        assertTrue(s.isSelected(route, 3, 64, -5));
        assertFalse(s.isSelected(route, 3, 64, -4));
        assertFalse(s.isSelected(UUID.randomUUID(), 3, 64, -5));
        assertTrue(s.clearRouteSelection());
        assertFalse(s.clearRouteSelection());
        assertNull(s.routeId());
    }

    @Test
    void modeAndContextChangesClearRouteSelectionAndGuard() {
        SelectionState s = new SelectionState();
        s.updateContext(ctx(T1, "overworld", 0));
        s.setMode(OrdersMode.PATROL);
        s.selectPoint(UUID.randomUUID(), 1, 2, 3);
        s.rememberGuard(UUID.randomUUID(), 0);
        s.setMode(OrdersMode.PATROL);
        assertTrue(s.hasRouteSelection());
        assertNotNull(s.guard(1));
        s.updateContext(ctx(T1, "overworld", 0));
        assertTrue(s.hasRouteSelection());
        s.updateContext(ctx(T1, "overworld", 1));
        assertFalse(s.hasRouteSelection());
        assertNull(s.guard(1));

        s.selectPoint(UUID.randomUUID(), 1, 2, 3);
        s.rememberGuard(UUID.randomUUID(), 0);
        s.cycleMode(1);
        assertFalse(s.hasRouteSelection());
        assertNull(s.guard(1));

        s.selectPoint(UUID.randomUUID(), 1, 2, 3);
        s.updateContext(null);
        assertFalse(s.hasRouteSelection());
    }

    @Test
    void rememberedGuardExpiresAfter600Ticks() {
        SelectionState s = new SelectionState();
        UUID guard = UUID.randomUUID();
        s.rememberGuard(guard, 100);
        assertEquals(guard, s.guard(100));
        assertEquals(guard, s.guard(699));
        assertNull(s.guard(700));
        assertNull(s.guard(701));
        s.rememberGuard(guard, 1000);
        assertTrue(s.forgetGuard());
        assertFalse(s.forgetGuard());
        assertNull(s.guard(1001));
    }

    /** M4-S3: with the camp selected the mode cycle skips patrol both ways, and a patrol mode is left for the next one. */
    @Test
    void campSelectionSkipsThePatrolMode() {
        SelectionState s = new SelectionState();
        s.setMode(OrdersMode.POST);
        s.cycleMode(1, true);
        assertEquals(OrdersMode.REMOVE, s.mode());
        s.cycleMode(-1, true);
        assertEquals(OrdersMode.POST, s.mode());
        s.cycleMode(-3, true);
        assertEquals(OrdersMode.REMOVE, s.mode(), "post, circle, rectangle, (wrap) remove");
        s.cycleMode(1, false);
        assertEquals(OrdersMode.RECTANGLE, s.mode());
        s.setMode(OrdersMode.PATROL);
        s.ensureAvailable(false);
        assertEquals(OrdersMode.PATROL, s.mode(), "territories keep patrol");
        s.ensureAvailable(true);
        assertEquals(OrdersMode.REMOVE, s.mode());
        for (OrdersMode m : OrdersMode.values()) assertEquals(m != OrdersMode.PATROL, m.availableFor(true), m.name());
    }
}
