package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.PersonalMapModel;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.network.CampSummary;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.PersonalView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class PersonalMapModelTest {
    private static final ResourceKey<Level> OVERWORLD = Level.OVERWORLD;
    private static final ResourceKey<Level> NETHER = Level.NETHER;

    private static GlobalPos at(ResourceKey<Level> dim, int x, int z) {
        return GlobalPos.of(dim, new BlockPos(x, 64, z));
    }

    private static PersonalRow row(boolean loaded, ResourceKey<Level> dim, int x, int z) {
        return new PersonalRow(UUID.randomUUID(), loaded ? 1 : -1, "", GuardKind.PERSONAL, GuardRole.UNASSIGNED, "", at(dim, x, z),
                loaded, loaded ? 5 : -1, false, FollowState.NONE, false, true, true, "", false);
    }

    private static CampSummary camp(ResourceKey<Level> dim) {
        return new CampSummary(at(dim, 100, -50), CircleArea.of(100, -50, 12, 60, 70),
                List.of(new Post(UUID.randomUUID(), new BlockPos(105, 64, -50), "Gate")), 24, 2);
    }

    private static PersonalView view(Optional<CampSummary> camp, List<PersonalRow> rows) {
        return new PersonalView(rows, List.of(), camp, Optional.empty(), at(OVERWORLD, 3, 7), true, 8, rows.size(), 0, PersonalView.NO_RANK);
    }

    @Test
    void campBecomesOneTerritoryWithAreaAndPosts() {
        var r = PersonalMapModel.of(view(Optional.of(camp(OVERWORLD)), List.of()), "Camp");
        var t = r.camp().orElseThrow();
        assertEquals(1, t.areas().size());
        assertEquals(1, t.posts().size());
        assertEquals("Camp", t.name());
        // The one area carries the camp label, so no tooltip ever shows the internal "Area 1".
        assertEquals("Camp", io.github.linusx1402.garrison.client.orders.DisplayNames.area(t.areas().get(0).name(), 0));
        assertEquals(100, r.centreX());
        assertEquals(-50, r.centreZ());
        assertTrue(r.campElsewhere().isEmpty());
    }

    @Test
    void noCampCentresOnTheSnappedPlayerSpot() {
        var r = PersonalMapModel.of(view(Optional.empty(), List.of()), "Camp");
        assertTrue(r.camp().isEmpty());
        assertTrue(r.campElsewhere().isEmpty());
        assertEquals(16, r.centreX());
        assertEquals(16, r.centreZ());
        assertEquals(3, r.playerX());
        assertTrue(r.guards().isEmpty());
    }

    @Test
    void campInAnotherDimensionIsNotDrawnButReported() {
        var r = PersonalMapModel.of(view(Optional.of(camp(NETHER)), List.of()), "Camp");
        assertTrue(r.camp().isEmpty());
        assertEquals(at(NETHER, 100, -50), r.campElsewhere().orElseThrow());
        assertEquals(16, r.centreX());
    }

    @Test
    void onlyLoadedGuardsInThisDimensionGetMarkers() {
        PersonalRow loaded = row(true, OVERWORLD, 10, 20);
        var rows = List.of(row(false, OVERWORLD, 1, 1), loaded, row(true, NETHER, 2, 2));
        var r = PersonalMapModel.of(view(Optional.empty(), rows), "Camp");
        assertEquals(1, r.guards().size());
        var m = r.guards().getFirst();
        assertEquals(loaded.guard(), m.guard());
        assertEquals(2, m.number());
        assertEquals(10.5, m.x());
        assertEquals(20.5, m.z());
    }

    @Test
    void markersAreCapped() {
        List<PersonalRow> rows = new ArrayList<>();
        for (int i = 0; i < 300; i++) rows.add(row(true, OVERWORLD, i, i));
        var r = PersonalMapModel.of(new PersonalView(rows, List.of(), Optional.empty(), Optional.empty(), at(OVERWORLD, 0, 0), true, 8, 300, 0, PersonalView.NO_RANK), "Camp");
        assertEquals(PersonalMapModel.MAX_MARKERS, r.guards().size());
    }

    @Test
    void snapKeepsTheCentreOnAGrid() {
        assertEquals(-16, PersonalMapModel.snap(-1));
        assertEquals(16, PersonalMapModel.snap(0));
        assertEquals(16, PersonalMapModel.snap(31));
        assertEquals(48, PersonalMapModel.snap(32));
    }

    @Test
    void campRouteIsInTheModelWithItsShownName() {
        var route = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "",
                List.of(new BlockPos(101, 64, -50), new BlockPos(108, 64, -50)), Optional.empty());
        CampSummary c = camp(OVERWORLD);
        CampSummary withRoute = new CampSummary(c.centre(), c.area(), c.posts(), List.of(route), c.maxRadius(), c.maxPosts());
        var t = PersonalMapModel.of(view(Optional.of(withRoute), List.of()), "Camp").camp().orElseThrow();
        assertEquals(1, t.routes().size());
        assertEquals(route.points(), t.routes().getFirst().points());
        assertEquals("Camp route 1", t.routes().getFirst().name());
    }
}
