package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class RemovalAndChecksTest {
    private static Territory territory(List<AreaEntry> areas, List<Post> posts, List<BlockPos> patrol) {
        List<io.github.linusx1402.garrison.model.PatrolRoute> routes = patrol.isEmpty() ? List.of()
                : List.of(new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "Route 1", patrol));
        return new Territory(UUID.randomUUID(), "t", UUID.randomUUID(), areas, posts, routes);
    }

    @Test
    void smallestContainingAreaWins() {
        AreaEntry big = new AreaEntry(UUID.randomUUID(), RectArea.of(0, 60, 0, 40, 70, 40), "Big");
        AreaEntry small = new AreaEntry(UUID.randomUUID(), RectArea.of(5, 60, 5, 8, 70, 8), "Small");
        AreaEntry circle = new AreaEntry(UUID.randomUUID(), CircleArea.of(6, 6, 20, 60, 70), "Circle");
        Territory t = territory(List.of(big, small, circle), List.of(), List.of());
        assertEquals(small, ((Removal.OfArea) Removal.find(t, 6, 64, 6)).entry());
        assertEquals(circle, ((Removal.OfArea) Removal.find(t, 20, 64, 6)).entry()); // inside the circle and the big rectangle; the circle has less volume
    }

    @Test
    void nothingAimedAtGivesNull() {
        Territory t = territory(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(0, 60, 0, 4, 70, 4))), List.of(), List.of());
        assertNull(Removal.find(t, 50, 64, 50));
    }

    @Test
    void pointsBeatAreasAndMatchTheBlockBelow() {
        Post post = new Post(UUID.randomUUID(), new BlockPos(2, 65, 2));
        Territory t = territory(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(0, 60, 0, 4, 70, 4))),
                List.of(post), List.of(new BlockPos(3, 65, 0)));
        assertEquals(post, ((Removal.OfPost) Removal.find(t, 2, 64, 2)).post()); // aimed at the block it stands on
        assertEquals(post, ((Removal.OfPost) Removal.find(t, 2, 65, 2)).post());
        Removal.OfPatrolPoint p = (Removal.OfPatrolPoint) Removal.find(t, 3, 64, 0);
        assertEquals(0, p.index());
        assertInstanceOf(Removal.OfArea.class, Removal.find(t, 1, 64, 1));
    }

    @Test
    void shapeChecksMirrorTheServerLimits() {
        // 128 wide is fine, 129 is not; height 64 is fine, 65 is not.
        assertEquals(Optional.empty(), ClientChecks.checkArea(RectArea.of(0, 60, 0, 127, 123, 127), 0, 64, 70, 64, -64, 319));
        assertEquals(Optional.of("shape_size"), ClientChecks.checkArea(RectArea.of(0, 60, 0, 128, 70, 10), 0, 64, 70, 5, -64, 319));
        assertEquals(Optional.of("shape_size"), ClientChecks.checkArea(RectArea.of(0, 60, 0, 10, 124, 10), 0, 5, 70, 5, -64, 319));
        assertEquals(Optional.of("shape_size"), ClientChecks.checkArea(CircleArea.of(0, 0, 65, 60, 70), 0, 0, 64, 0, -64, 319));
        assertEquals(Optional.empty(), ClientChecks.checkArea(CircleArea.of(0, 0, 64, 60, 70), 0, 0, 64, 0, -64, 319));
        assertEquals(Optional.of("shape_bounds"), ClientChecks.checkArea(RectArea.of(0, -70, 0, 3, -60, 3), 0, 0, -65, 0, -64, 319));
        assertEquals(Optional.of("shape_bounds"), ClientChecks.checkArea(RectArea.of(0, 300, 0, 3, 320, 3), 0, 0, 300, 0, -64, 319));
        assertEquals(Optional.of("shape_far_player"), ClientChecks.checkArea(RectArea.of(100, 60, 0, 103, 70, 3), 0, 0, 64, 0, -64, 319));
        assertEquals(Optional.of("limit_areas"), ClientChecks.checkArea(RectArea.of(0, 60, 0, 3, 70, 3), 32, 0, 64, 0, -64, 319));
    }

    @Test
    void spotChecks() {
        assertEquals(Optional.empty(), ClientChecks.checkSpot(0, 64, 0, 3, 32, 10, -64, 319));
        assertEquals(Optional.of("limit_posts"), ClientChecks.checkSpot(0, 64, 0, 32, 32, 10, -64, 319));
        assertEquals(Optional.of("shape_far_player"), ClientChecks.checkSpot(0, 64, 0, 0, 32, 64.5, -64, 319));
        assertEquals(Optional.of("shape_bounds"), ClientChecks.checkSpot(0, 400, 0, 0, 32, 5, -64, 319));
    }

    @Test
    void patrolSpacingChecksBothNeighbours() {
        net.minecraft.core.BlockPos a = new net.minecraft.core.BlockPos(0, 64, 0);
        net.minecraft.core.BlockPos b = new net.minecraft.core.BlockPos(40, 64, 0);
        // Exactly max from the previous neighbour is fine; one block more is refused.
        assertEquals(Optional.empty(), ClientChecks.checkSpacing(new net.minecraft.core.BlockPos(64, 64, 0), a, null, 64));
        assertEquals(Optional.of("patrol_spacing"), ClientChecks.checkSpacing(new net.minecraft.core.BlockPos(65, 64, 0), a, null, 64));
        // Height is ignored.
        assertEquals(Optional.empty(), ClientChecks.checkSpacing(new net.minecraft.core.BlockPos(64, 200, 0), a, null, 64));
        // Between two points both neighbours count.
        assertEquals(Optional.empty(), ClientChecks.checkSpacing(new net.minecraft.core.BlockPos(30, 64, 0), a, b, 64));
        assertEquals(Optional.of("patrol_spacing"), ClientChecks.checkSpacing(new net.minecraft.core.BlockPos(-35, 64, 0), a, b, 64));
        assertEquals(Optional.of("patrol_spacing"), ClientChecks.checkSpacing(new net.minecraft.core.BlockPos(105, 64, 0), a, b, 64));
    }

    @Test
    void patrolSpacingCoversTheClosingLink() {
        java.util.List<net.minecraft.core.BlockPos> line = java.util.List.of(new net.minecraft.core.BlockPos(0, 64, 0),
                new net.minecraft.core.BlockPos(64, 64, 0), new net.minecraft.core.BlockPos(128, 64, 0), new net.minecraft.core.BlockPos(192, 64, 0));
        // Open route (no join): only consecutive points are checked, the 192 block gap to point 0 is fine (M3d-S4).
        assertEquals(Optional.empty(), ClientChecks.checkClosing(line, Optional.empty(), 64));
        // Closed route joined at point 0: the 192 block closing link is refused.
        assertEquals(Optional.of("patrol_spacing"), ClientChecks.checkClosing(line, Optional.of(0), 64));
        // Joined at point 2: last point to point 2 is 64 blocks, fine; joined at 1 it is 128.
        assertEquals(Optional.empty(), ClientChecks.checkClosing(line, Optional.of(2), 64));
        assertEquals(Optional.of("patrol_spacing"), ClientChecks.checkClosing(line, Optional.of(1), 64));
        // A join on the last point links to the one before it (RouteMath.cycle).
        assertEquals(Optional.empty(), ClientChecks.checkClosing(line, Optional.of(3), 64));
        assertEquals(Optional.empty(), ClientChecks.checkClosing(line.subList(0, 1), Optional.empty(), 64));
    }

    @Test
    void aRectangleOutlineIsATwelveLineBoxHoweverLarge() {
        Scene scene = new Scene();
        PreviewBuilder.outline(scene, RectArea.of(0, 60, 0, 127, 123, 127), 1);
        assertEquals(12, scene.lines().size());
        assertEquals(0, scene.quads().size());
    }

    @Test
    void aFlatAreaIsFoundByAimingAtItsGround() {
        AreaEntry flat = new AreaEntry(UUID.randomUUID(), RectArea.of(0, 65, 0, 4, 65, 4), "Flat");
        Territory t = territory(List.of(flat), List.of(), List.of());
        assertEquals(flat, ((Removal.OfArea) Removal.find(t, 2, 64, 2)).entry()); // the ground below the 1-high area
        assertEquals(flat, ((Removal.OfArea) Removal.find(t, 2, 65, 2)).entry());
        assertNull(Removal.find(t, 2, 63, 2));
        assertNull(Removal.find(t, 2, 66, 2));
    }

    @Test
    void landChecksUseTheClaimedChunksLikeTheServer() {
        // Claimed: chunks x 0..1 on z 0 (blocks 0..31, 0..15).
        java.util.Set<net.minecraft.world.level.ChunkPos> land = java.util.Set.of(new net.minecraft.world.level.ChunkPos(0, 0), new net.minecraft.world.level.ChunkPos(1, 0));
        assertEquals(Optional.empty(), ClientChecks.checkLand(new BlockPos(31, 64, 15), null, land));
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(new BlockPos(32, 64, 0), null, land));
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(new BlockPos(0, 64, 16), null, land));
        io.github.linusx1402.garrison.model.PatrolRoute out = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "r",
                List.of(new BlockPos(2, 64, 2), new BlockPos(40, 64, 2)));
        assertEquals(Optional.of("route_outside_land"), ClientChecks.checkLand(new BlockPos(5, 64, 5), out, land));
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(new BlockPos(50, 64, 5), out, land));
        assertEquals(Optional.empty(), ClientChecks.checkLand(new BlockPos(5, 64, 5), out.removePoint(1), land));
        assertEquals(Optional.empty(), ClientChecks.checkLand(RectArea.of(0, 60, 0, 31, 70, 15), land));
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(RectArea.of(0, 60, 0, 32, 70, 15), land));
        assertEquals(Optional.empty(), ClientChecks.checkLand(CircleArea.of(16, 8, 7, 60, 70), land));
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(CircleArea.of(16, 8, 9, 60, 70), land));
    }

    @Test
    void landlessFrameRefusesEverything() {
        java.util.Set<net.minecraft.world.level.ChunkPos> none = java.util.Set.of();
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(new BlockPos(0, 64, 0), null, none));
        assertEquals(Optional.of("shape_outside_land"), ClientChecks.checkLand(RectArea.of(0, 60, 0, 1, 61, 1), none));
    }

    // ---- M4-S3: the camp variants (the same CampRules the server uses) ----

    private static final BlockPos CAMP = new BlockPos(100, 64, 100);

    @Test
    void campAreaMustStayWithinTheCampRadius() {
        // Player stands at the centre, so only the camp rule can refuse.
        assertEquals(Optional.empty(), ClientChecks.checkCampArea(CircleArea.of(100, 100, 24, 62, 70), 100, 64, 100, -64, 320, CAMP, 24));
        assertEquals(Optional.of("camp.too_far"), ClientChecks.checkCampArea(CircleArea.of(100, 100, 25, 62, 70), 100, 64, 100, -64, 320, CAMP, 24));
        assertEquals(Optional.of("camp.too_far"), ClientChecks.checkCampArea(CircleArea.of(110, 100, 15, 62, 70), 100, 64, 100, -64, 320, CAMP, 24));
        // Rectangle corners: (16, 17) is 23.3 from the centre, (15, 20) is 25.
        assertEquals(Optional.empty(), ClientChecks.checkCampArea(RectArea.of(84, 62, 83, 116, 70, 117), 100, 64, 100, -64, 320, CAMP, 24));
        assertEquals(Optional.of("camp.too_far"), ClientChecks.checkCampArea(RectArea.of(85, 62, 80, 115, 70, 120), 100, 64, 100, -64, 320, CAMP, 24));
        // The camp area replaces the old one, so the territory area count never refuses it; the general checks still apply.
        assertEquals(Optional.of("shape_size"), ClientChecks.checkCampArea(CircleArea.of(100, 100, 4, 0, 100), 100, 64, 100, -64, 320, CAMP, 24));
        assertEquals(Optional.of("shape_far_player"), ClientChecks.checkCampArea(CircleArea.of(100, 100, 4, 62, 70), 300, 64, 300, -64, 320, CAMP, 24));
    }

    @Test
    void campPostsCountAgainstTheCampLimitAndRadius() {
        assertEquals(Optional.empty(), ClientChecks.checkCampPost(124, 64, 100, 0, 2, 5, -64, 320, CAMP, 24));
        assertEquals(Optional.empty(), ClientChecks.checkCampPost(124, 64, 100, 1, 2, 5, -64, 320, CAMP, 24));
        assertEquals(Optional.of("camp.limit_posts"), ClientChecks.checkCampPost(101, 64, 100, 2, 2, 5, -64, 320, CAMP, 24));
        assertEquals(Optional.of("camp.limit_posts"), ClientChecks.checkCampPost(101, 64, 100, 0, 0, 5, -64, 320, CAMP, 24), "0 posts allowed");
        assertEquals(Optional.of("camp.too_far"), ClientChecks.checkCampPost(125, 64, 100, 0, 2, 5, -64, 320, CAMP, 24));
        assertEquals(Optional.of("camp.too_far"), ClientChecks.checkCampPost(118, 64, 118, 0, 2, 5, -64, 320, CAMP, 24), "diagonal 25.5");
        assertEquals(Optional.of("shape_far_player"), ClientChecks.checkCampPost(110, 64, 100, 0, 2, 80, -64, 320, CAMP, 24));
        assertEquals(Optional.of("shape_bounds"), ClientChecks.checkCampPost(110, 400, 100, 0, 2, 5, -64, 320, CAMP, 24));
    }

    @Test
    void campResultsMapToTheCampTexts() {
        assertEquals("message.guardvillagersgarrison.camp.too_far", ClientChecks.langKey("camp.too_far"));
        assertEquals("message.guardvillagersgarrison.camp.camp_other_dimension", ClientChecks.langKey(ClientChecks.CAMP_OTHER_DIMENSION));
        assertEquals("message.guardvillagersgarrison.territory.shape_size", ClientChecks.langKey("shape_size"));
    }

    @Test
    void campRemovalFindsPostsButNeverTheArea() {
        Post post = new Post(UUID.randomUUID(), new BlockPos(102, 65, 100), "Camp post 1");
        Territory camp = territory(List.of(new AreaEntry(UUID.randomUUID(), CircleArea.of(100, 100, 12, 62, 70))), List.of(post), List.of());
        assertInstanceOf(Removal.OfArea.class, Removal.find(camp, 100, 64, 100), "a territory finds the area");
        assertNull(Removal.find(camp, 100, 64, 100, false), "the camp area is replaced, never removed");
        assertEquals(post, ((Removal.OfPost) Removal.find(camp, 102, 64, 100, false)).post());
    }
}
