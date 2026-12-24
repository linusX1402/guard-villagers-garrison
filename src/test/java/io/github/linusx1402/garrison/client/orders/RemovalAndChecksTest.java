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
        return new Territory(UUID.randomUUID(), "t", UUID.randomUUID(), UUID.randomUUID(), areas, posts, routes);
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
}
