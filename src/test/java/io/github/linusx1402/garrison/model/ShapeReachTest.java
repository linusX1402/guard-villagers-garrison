package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class ShapeReachTest {
    private static final BlockPos CENTRE = new BlockPos(-300, 64, 700);

    @Test
    void reachPerKind() {
        assertEquals(128, ShapeReach.reach(SettlementKind.VILLAGE, 96, 32, 192));
        assertEquals(192, ShapeReach.reach(SettlementKind.BOARD, 96, 32, 192));
        assertEquals(40, ShapeReach.reach(SettlementKind.VILLAGE, 16, 24, 500));
        assertEquals(500, ShapeReach.reach(SettlementKind.BOARD, 16, 24, 500));
    }

    @Test
    void farthestOfRectangleAndCircle() {
        RectArea r = RectArea.of(-300 + 10, 60, 700 - 30, -300 + 100, 70, 700 + 20);
        assertEquals(Math.hypot(100, 30), ShapeReach.farthest(r, -300, 700), 1e-9);
        // The centre inside the rectangle: the farthest corner still counts.
        RectArea around = RectArea.of(-310, 60, 690, -280, 70, 740);
        assertEquals(Math.hypot(20, 40), ShapeReach.farthest(around, -300, 700), 1e-9);
        CircleArea c = CircleArea.of(-300 + 60, 700 - 80, 25, 60, 70);
        assertEquals(100 + 25, ShapeReach.farthest(c, -300, 700), 1e-9);
    }

    @Test
    void beyondFindsAreaWhoseCornerIsOutWhileItsCentreIsIn() {
        UUID area = UUID.randomUUID();
        // Centre of the rectangle 90 from the settlement centre, far corner hypot(125, 20) > 120.
        RectArea r = RectArea.of(-300 + 55, 60, 700 - 20, -300 + 125, 70, 700 + 20);
        Territory t = Territory.create(UUID.randomUUID(), "t", UUID.randomUUID(), UUID.randomUUID())
                .withAreas(List.of(new AreaEntry(area, r)));
        assertEquals(List.of(area), ShapeReach.beyond(t, CENTRE, 120));
        assertEquals(List.of(), ShapeReach.beyond(t, CENTRE, 130));
    }

    @Test
    void beyondUsesHorizontalDistanceForPostsAndRoutes() {
        UUID near = UUID.randomUUID();
        UUID far = UUID.randomUUID();
        UUID route = UUID.randomUUID();
        UUID fine = UUID.randomUUID();
        Territory t = Territory.create(UUID.randomUUID(), "t", UUID.randomUUID(), UUID.randomUUID())
                .withPosts(List.of(new Post(near, CENTRE.offset(128, 200, 0), ""), new Post(far, CENTRE.offset(129, 0, 0), "")))
                .withRoutes(List.of(new PatrolRoute(route, "a", List.of(CENTRE.offset(10, 0, 0), CENTRE.offset(0, 0, -140))),
                        new PatrolRoute(fine, "b", List.of(CENTRE.offset(10, 0, 0), CENTRE.offset(60, 0, 0)))));
        assertEquals(List.of(far, route), ShapeReach.beyond(t, CENTRE, 128));
    }
}
