package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class ShapeMathTest {
    private static final BlockPos CENTRE = new BlockPos(-300, 64, 700);

    @Test
    void farthestOfRectangleAndCircle() {
        RectArea r = RectArea.of(-300 + 10, 60, 700 - 30, -300 + 100, 70, 700 + 20);
        assertEquals(Math.hypot(100, 30), ShapeMath.farthest(r, -300, 700), 1e-9);
        // The centre inside the rectangle: the farthest corner still counts.
        RectArea around = RectArea.of(-310, 60, 690, -280, 70, 740);
        assertEquals(Math.hypot(20, 40), ShapeMath.farthest(around, -300, 700), 1e-9);
        CircleArea c = CircleArea.of(-300 + 60, 700 - 80, 25, 60, 70);
        assertEquals(100 + 25, ShapeMath.farthest(c, -300, 700), 1e-9);
    }

    @Test
    void distanceIsHorizontal() {
        assertEquals(129, ShapeMath.distance(CENTRE.offset(129, 200, 0), CENTRE), 1e-9);
        assertEquals(5, ShapeMath.distance(CENTRE.offset(3, -40, 4), CENTRE), 1e-9);
    }

    @Test
    void routeBeyondUsesHorizontalDistance() {
        PatrolRoute far = new PatrolRoute(UUID.randomUUID(), "a", List.of(CENTRE.offset(10, 0, 0), CENTRE.offset(0, 0, -140)));
        PatrolRoute fine = new PatrolRoute(UUID.randomUUID(), "b", List.of(CENTRE.offset(10, 0, 0), CENTRE.offset(60, 0, 0)));
        assertTrue(ShapeMath.routeBeyond(far, CENTRE, 128));
        assertFalse(ShapeMath.routeBeyond(fine, CENTRE, 128));
        assertFalse(ShapeMath.routeBeyond(far, CENTRE, 140));
    }
}
