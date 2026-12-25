package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class PlaceNamesTest {
    private static final BlockPos P0 = BlockPos.ZERO;
    private static final BlockPos P1 = new BlockPos(5, 0, 0);
    private static final Post GATE = new Post(new UUID(1, 1), P0, "Gate");
    private static final Post BLANK = new Post(new UUID(1, 2), P1, "");
    private static final PatrolRoute SHORT = new PatrolRoute(new UUID(2, 1), "Stub", List.of(P0), Optional.empty());
    private static final PatrolRoute WALL = new PatrolRoute(new UUID(2, 2), "Wall", List.of(P0, P1), Optional.empty());
    private static final PatrolRoute RING = new PatrolRoute(new UUID(2, 3), "", List.of(P0, P1), Optional.empty());
    private static final Territory T = new Territory(new UUID(3, 1), "Eastwatch", new UUID(3, 2), new UUID(3, 3),
            List.of(), List.of(GATE, BLANK), List.of(SHORT, WALL, RING));
    private static final PatrolRoute CAMP_ROUTE_NAMED = new PatrolRoute(new UUID(4, 1), "Fence", List.of(P0, P1), Optional.empty());
    private static final PatrolRoute CAMP_ROUTE_LEGACY = new PatrolRoute(new UUID(4, 2), "Camp route", List.of(P0, P1), Optional.empty());
    private static final Camp CAMP = new Camp(new UUID(4, 0), net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, P0),
            new io.github.linusx1402.garrison.model.CircleArea(0, 0, 10, 0, 10), List.of(GATE, BLANK), List.of(CAMP_ROUTE_NAMED, CAMP_ROUTE_LEGACY));

    private static String of(GuardRole role, Optional<UUID> post, Optional<UUID> route) {
        return PlaceNames.of(Optional.of(T), Optional.of(CAMP), role, post, route);
    }

    @Test
    void campNamesGoOnlyToTheCampOwner() {
        UUID owner = new UUID(9, 1);
        UUID other = new UUID(9, 2);
        java.util.function.Function<UUID, Optional<Camp>> camps = id -> id.equals(owner) ? Optional.of(CAMP) : Optional.empty();
        Optional<Camp> forOwner = PlaceNames.campFor(camps, Optional.of(owner), owner);
        assertEquals("Gate", PlaceNames.of(Optional.empty(), forOwner, GuardRole.CAMP_POST, Optional.of(GATE.id()), Optional.empty()));
        Optional<Camp> forOther = PlaceNames.campFor(camps, Optional.of(owner), other);
        assertEquals(Optional.empty(), forOther);
        assertEquals("", PlaceNames.of(Optional.empty(), forOther, GuardRole.CAMP_POST, Optional.of(GATE.id()), Optional.empty()));
        assertEquals(Optional.empty(), PlaceNames.campFor(camps, Optional.empty(), other));
    }

    @Test
    void areaGuardsShowTheTerritory() {
        assertEquals("Eastwatch", of(GuardRole.AREA, Optional.empty(), Optional.empty()));
    }

    @Test
    void postGuardsShowThePostNameOrItsNumber() {
        assertEquals("Gate", of(GuardRole.POST, Optional.of(GATE.id()), Optional.empty()));
        assertEquals("Post 2", of(GuardRole.POST, Optional.of(BLANK.id()), Optional.empty()));
        assertEquals("", of(GuardRole.POST, Optional.of(new UUID(9, 9)), Optional.empty()));
    }

    @Test
    void patrolGuardsShowTheWalkedRoute() {
        assertEquals("Wall", of(GuardRole.PATROL, Optional.empty(), Optional.of(WALL.id())));
        assertEquals("Route 3", of(GuardRole.PATROL, Optional.empty(), Optional.of(RING.id())));
        assertEquals("Wall", of(GuardRole.PATROL, Optional.empty(), Optional.of(SHORT.id())), "a route too short falls back to the first walkable one");
        assertEquals("Wall", of(GuardRole.PATROL, Optional.empty(), Optional.empty()));
    }

    @Test
    void campGuardsShowTheCampPostOrRoute() {
        assertEquals("Gate", of(GuardRole.CAMP_POST, Optional.of(GATE.id()), Optional.empty()));
        assertEquals("Post 2", of(GuardRole.CAMP_POST, Optional.of(BLANK.id()), Optional.empty()));
        assertEquals("Fence", of(GuardRole.CAMP_ROUTE, Optional.empty(), Optional.of(CAMP_ROUTE_NAMED.id())));
        assertEquals("Camp route 2", of(GuardRole.CAMP_ROUTE, Optional.empty(), Optional.of(CAMP_ROUTE_LEGACY.id())));
        assertEquals("", of(GuardRole.CAMP_ROUTE, Optional.empty(), Optional.of(new UUID(9, 9))));
    }

    @Test
    void missingTerritoryOrCampGivesNothing() {
        assertEquals("", PlaceNames.of(Optional.empty(), Optional.empty(), GuardRole.POST, Optional.of(GATE.id()), Optional.empty()));
        assertEquals("", PlaceNames.of(Optional.empty(), Optional.empty(), GuardRole.CAMP_POST, Optional.of(GATE.id()), Optional.empty()));
        assertEquals("", PlaceNames.of(Optional.of(T), Optional.of(CAMP), GuardRole.HOME, Optional.empty(), Optional.empty()));
    }
}
