package io.github.linusx1402.garrison.client.orders;

import static io.github.linusx1402.garrison.client.orders.GuardClicks.Kind.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.orders.GuardClicks.Kind;
import io.github.linusx1402.garrison.client.orders.GuardClicks.Place;
import io.github.linusx1402.garrison.client.orders.GuardClicks.Target;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.Assigned;
import io.github.linusx1402.garrison.network.GuardAssignment;
import io.github.linusx1402.garrison.network.GuardFocus;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** What a click means in guard mode, and which place the crosshair names. */
class GuardClicksTest {
    private static final int ALL = -1;
    private static final Post EAST = new Post(UUID.randomUUID(), new BlockPos(3, 64, 0), "East gate");
    private static final Post WEST = new Post(UUID.randomUUID(), new BlockPos(-3, 64, 0), "");
    private static final PatrolRoute WALK = new PatrolRoute(UUID.randomUUID(), "", List.of(new BlockPos(2, 64, 2), new BlockPos(-2, 64, 2)));
    private static final PatrolRoute SHORT = new PatrolRoute(UUID.randomUUID(), "Stub", List.of(new BlockPos(0, 64, -3)));
    private static final Territory GATE = new Territory(UUID.randomUUID(), "Gate", UUID.randomUUID(),
            List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(-5, 60, -5, 5, 70, 5))), List.of(EAST, WEST), List.of(WALK, SHORT));

    private static GuardFocus guard(Optional<UUID> post) {
        return new GuardFocus(UUID.randomUUID(), 7, "Ulf", ALL, GuardRole.HOME, Optional.empty(),
                new GuardAssignment(post, Optional.empty(), 2, Optional.empty()), 32, GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO));
    }

    /** The place meant by the floor block below {@code spot}. */
    private static Target at(BlockPos spot, List<Assigned> assigned, GuardFocus guard) {
        return GuardClicks.target(Removal.find(GATE, spot.getX(), spot.getY() - 1, spot.getZ()), GATE, assigned, guard);
    }

    private static Kind click(Target target) {
        return GuardClicks.decide(false, true, true, true, false, ALL, target);
    }

    @Test
    void aFreePostTakesTheGuardAndATakenOneNamesItsHolder() {
        GuardFocus ulf = guard(Optional.empty());
        Target free = at(EAST.pos(), List.of(), ulf);
        assertEquals(new Target(Place.POST, EAST.id(), "East gate", 0, "", true), free);
        assertEquals(ASSIGN_POST, click(free));
        Target taken = at(EAST.pos(), List.of(new Assigned(EAST.id(), 1, "Rex #1")), ulf);
        assertEquals("Rex #1", taken.holder());
        assertEquals(POST_TAKEN, click(taken));
        assertFalse(click(taken).assigns());
        assertEquals("Post 2", at(WEST.pos(), List.of(), ulf).name());
    }

    @Test
    void theGuardsOwnPostIsNotTaken() {
        assertEquals(ASSIGN_POST, click(at(EAST.pos(), List.of(new Assigned(EAST.id(), 1, "Ulf #2")), guard(Optional.of(EAST.id())))));
    }

    @Test
    void postsAndRoutePointsComeBeforeTheAreaAroundThem() {
        GuardFocus ulf = guard(Optional.empty());
        List<Assigned> assigned = List.of(new Assigned(WALK.id(), 3, "Rex"), new Assigned(GATE.id(), 2, "Bob"));
        for (BlockPos point : WALK.points()) {
            Target route = at(point, assigned, ulf);
            assertEquals(new Target(Place.ROUTE, WALK.id(), "Route 1", 3, "", true), route);
            assertEquals(ASSIGN_ROUTE, click(route));
        }
        Target area = at(new BlockPos(0, 64, 0), assigned, ulf);
        assertEquals(new Target(Place.AREA, GATE.id(), "Gate", 2, "", true), area);
        assertEquals(ASSIGN_AREA, click(area));
        assertEquals(ROUTE_SHORT, click(at(SHORT.points().getFirst(), assigned, ulf)));
        assertEquals(Target.NONE, at(new BlockPos(50, 64, 0), assigned, ulf));
    }

    @Test
    void clicksWithoutAPlace() {
        assertEquals(NOTHING, click(Target.NONE));
        assertEquals(NO_PLACES, GuardClicks.decide(false, true, true, false, false, ALL, Target.NONE));
        for (boolean sneaking : new boolean[] {false, true}) {
            for (boolean loaded : new boolean[] {false, true}) {
                assertEquals(EXIT, GuardClicks.decide(sneaking, false, loaded, true, false, ALL, Target.NONE), "the air");
            }
        }
    }

    @Test
    void sneakClickMovesTheHomeWithOrWithoutATerritory() {
        Target post = at(EAST.pos(), List.of(), guard(Optional.empty()));
        assertEquals(MOVE_HOME, GuardClicks.decide(true, true, true, true, false, ALL, post));
        assertEquals(MOVE_HOME, GuardClicks.decide(true, true, true, false, false, Order.HOME.bit(), Target.NONE));
        assertEquals(DENIED, GuardClicks.decide(true, true, true, true, false, Order.ASSIGN.bit(), post));
    }

    /** Placement orders have no guard distance: the decision looks only at loaded, scroll and permission, however far the guard is. */
    @Test
    void aLoadedGuardFarAwayStillTakesPlacementOrders() {
        GuardFocus far = new GuardFocus(UUID.randomUUID(), 7, "Ulf", ALL, GuardRole.HOME, Optional.empty(),
                new GuardAssignment(Optional.empty(), Optional.empty(), 2, Optional.empty()), 32, GlobalPos.of(Level.OVERWORLD, new BlockPos(5_000, 64, 0)));
        Target post = at(EAST.pos(), List.of(), far);
        assertEquals(ASSIGN_POST, GuardClicks.decide(false, true, far.loaded(), true, false, ALL, post));
        assertEquals(MOVE_HOME, GuardClicks.decide(true, true, far.loaded(), true, false, ALL, post));
    }

    @Test
    void anUnloadedGuardTakesNoOrder() {
        Target post = at(EAST.pos(), List.of(), guard(Optional.empty()));
        assertEquals(NOT_LOADED, GuardClicks.decide(false, true, false, true, false, ALL, post));
        assertEquals(NOT_LOADED, GuardClicks.decide(true, true, false, true, false, ALL, post));
    }

    @Test
    void territoryAndCampNeedTheirOwnOrder() {
        Target post = at(EAST.pos(), List.of(), guard(Optional.empty()));
        assertEquals(ASSIGN_POST, GuardClicks.decide(false, true, true, true, false, Order.ASSIGN.bit(), post));
        assertEquals(DENIED, GuardClicks.decide(false, true, true, true, true, Order.ASSIGN.bit(), post));
        assertEquals(ASSIGN_POST, GuardClicks.decide(false, true, true, true, true, Order.CAMP.bit(), post));
        assertEquals(DENIED, GuardClicks.decide(false, true, true, true, false, Order.CAMP.bit(), post));
    }

    @Test
    void theHomeOfAGuardOnDutyIsSpare() {
        for (GuardRole role : GuardRole.values()) {
            assertEquals(role != GuardRole.HOME && role != GuardRole.STAY && role != GuardRole.UNASSIGNED, GuardClicks.homeIsSpare(role), role.name());
        }
        assertTrue(GuardClicks.homeIsSpare(GuardRole.CAMP_POST));
    }
}
