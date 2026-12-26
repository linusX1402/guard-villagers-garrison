package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.DutyLabel;
import io.github.linusx1402.garrison.client.screen.PostSlots;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.Assigned;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.network.GuardAssignment;
import io.github.linusx1402.garrison.network.PersonalRow;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** The pure text logic of the guard screens: duty names, the home line, who holds a post. */
class GuardPlacesTest {
    private static final Post GATE = new Post(UUID.randomUUID(), new BlockPos(1, 64, 1), "Gate");
    private static final Post UNNAMED = new Post(UUID.randomUUID(), new BlockPos(2, 64, 2), "");
    private static final PatrolRoute SHORT = new PatrolRoute(UUID.randomUUID(), "Stub", List.of(new BlockPos(0, 64, 0)), Optional.empty());
    private static final PatrolRoute WALL = new PatrolRoute(UUID.randomUUID(), "Wall walk",
            List.of(new BlockPos(0, 64, 0), new BlockPos(9, 64, 0)), Optional.empty());
    private static final Territory TERRITORY = new Territory(UUID.randomUUID(), "Eastwatch", UUID.randomUUID(), UUID.randomUUID(),
            List.of(), List.of(GATE, UNNAMED), List.of(SHORT, WALL));

    private static DutyLabel.Label duty(GuardRole role, Optional<UUID> post, Optional<UUID> route) {
        return DutyLabel.of(role, post, route, Optional.of(TERRITORY), List.of(), "");
    }

    @Test
    void postIsNamedByItsOwnName() {
        DutyLabel.Label l = duty(GuardRole.POST, Optional.of(GATE.id()), Optional.empty());
        assertEquals(DutyLabel.Kind.POST, l.kind());
        assertEquals("Gate", l.name());
    }

    @Test
    void unnamedPostFallsBackToItsPosition() {
        assertEquals("Post 2", duty(GuardRole.POST, Optional.of(UNNAMED.id()), Optional.empty()).name());
    }

    @Test
    void unknownPostLeavesTheNameEmpty() {
        DutyLabel.Label l = duty(GuardRole.POST, Optional.of(UUID.randomUUID()), Optional.empty());
        assertFalse(l.named());
        assertEquals(DutyLabel.Kind.POST, l.kind());
        assertFalse(duty(GuardRole.POST, Optional.empty(), Optional.empty()).named());
    }

    @Test
    void patrolNamesTheRouteItWalks() {
        assertEquals("Wall walk", duty(GuardRole.PATROL, Optional.empty(), Optional.of(WALL.id())).name());
        // No route of its own: the territory's first walkable one; a route with one point is not walked.
        assertEquals("Wall walk", duty(GuardRole.PATROL, Optional.empty(), Optional.empty()).name());
        assertEquals("Wall walk", duty(GuardRole.PATROL, Optional.empty(), Optional.of(SHORT.id())).name());
    }

    @Test
    void areaGuardsTheTerritory() {
        DutyLabel.Label l = duty(GuardRole.AREA, Optional.empty(), Optional.empty());
        assertEquals("Eastwatch", l.name());
        assertTrue(l.coversTerritory());
        // Without the territory at hand the fallback name is used.
        assertEquals("Fallback", DutyLabel.of(GuardRole.AREA, Optional.empty(), Optional.empty(), Optional.empty(), List.of(), "Fallback").name());
    }

    @Test
    void campDuties() {
        assertEquals(DutyLabel.Kind.CAMP_AREA, DutyLabel.of(GuardRole.CAMP, Optional.empty(), Optional.empty(), Optional.empty(), List.of(), "").kind());
        DutyLabel.Label post = DutyLabel.of(GuardRole.CAMP_POST, Optional.of(GATE.id()), Optional.empty(), Optional.empty(), List.of(GATE), "");
        assertEquals(DutyLabel.Kind.CAMP_POST, post.kind());
        assertEquals("Gate", post.name());
        assertFalse(DutyLabel.of(GuardRole.CAMP_POST, Optional.of(UUID.randomUUID()), Optional.empty(), Optional.empty(), List.of(GATE), "").named());
    }

    @Test
    void noDutyHasNoLabel() {
        for (GuardRole r : new GuardRole[]{GuardRole.UNASSIGNED, GuardRole.HOME, GuardRole.STAY}) {
            assertEquals(DutyLabel.Kind.NONE, duty(r, Optional.empty(), Optional.empty()).kind());
        }
    }

    @Test
    void homeShowsDistanceInTheSameDimensionElseTheDimension() {
        GlobalPos viewer = GlobalPos.of(Level.OVERWORLD, new BlockPos(0, 64, 0));
        var near = DutyLabel.Home.of(Optional.of(GlobalPos.of(Level.OVERWORLD, new BlockPos(30, 70, 40))), viewer).orElseThrow();
        assertEquals(50, near.distance());
        assertEquals(new BlockPos(30, 70, 40), near.pos());
        var other = DutyLabel.Home.of(Optional.of(GlobalPos.of(Level.NETHER, new BlockPos(3, 64, 4))), viewer).orElseThrow();
        assertEquals(-1, other.distance());
        assertEquals(Level.NETHER.identifier(), other.dimension());
        assertTrue(DutyLabel.Home.of(Optional.empty(), viewer).isEmpty());
    }

    @Test
    void postHolderIsAnotherGuardOnly() {
        UUID post = UUID.randomUUID();
        List<Assigned> assigned = List.of(new Assigned(post, 1, "Ulf #2"));
        assertEquals(Optional.of("Ulf #2"), PostSlots.holder(post, Optional.empty(), assigned, "x"));
        // The guard's own post stays free for it.
        assertEquals(Optional.empty(), PostSlots.holder(post, Optional.of(post), assigned, "x"));
        assertEquals(Optional.empty(), PostSlots.holder(UUID.randomUUID(), Optional.empty(), assigned, "x"));
        assertEquals(Optional.of("x"), PostSlots.holder(post, Optional.empty(), List.of(new Assigned(post, 1, "")), "x"));
    }

    private static PersonalRow row(UUID guard, String name, int number, GuardRole role, Optional<UUID> post) {
        return new PersonalRow(guard, 1, name, GuardKind.PERSONAL, role, "", GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), true, 0, false,
                FollowState.NONE, false, true, true, "", false, new GuardAssignment(post, Optional.empty(), number, Optional.empty()));
    }

    @Test
    void campHolderIsFoundByPostAndSkipsTheGuardItself() {
        UUID post = UUID.randomUUID();
        UUID me = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        List<PersonalRow> rows = List.of(row(me, "Ulf", 1, GuardRole.CAMP_POST, Optional.of(post)),
                row(other, "Ulf", 2, GuardRole.CAMP_POST, Optional.of(UUID.randomUUID())),
                row(UUID.randomUUID(), "", 3, GuardRole.CAMP_POST, Optional.of(post)));
        assertEquals(Optional.of("Guard #3"), PostSlots.campHolder(post, me, rows, "Guard"));
        assertEquals(Optional.empty(), PostSlots.campHolder(post, me, rows.subList(0, 2), "Guard"));
        assertEquals("Ulf #2", PostSlots.label(rows.get(1), "Guard"));
    }

    @Test
    void fallbackNameCoversPostRouteAndCampWhenTheLookupFindsNothing() {
        assertEquals("Gate", DutyLabel.of(GuardRole.POST, Optional.of(UUID.randomUUID()), Optional.empty(), Optional.empty(), List.of(), "Gate").name());
        assertEquals("Wall", DutyLabel.of(GuardRole.PATROL, Optional.empty(), Optional.empty(), Optional.empty(), List.of(), "Wall").name());
        assertEquals("Gate", DutyLabel.of(GuardRole.CAMP_POST, Optional.of(UUID.randomUUID()), Optional.empty(), Optional.empty(), List.of(), "Gate").name());
        assertEquals("Fence", DutyLabel.of(GuardRole.CAMP_ROUTE, Optional.empty(), Optional.empty(), Optional.empty(), List.of(), "Fence").name());
    }
}
