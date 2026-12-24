package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.RectArea;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** M4-S2: the camp's own limits, with the config values as parameters. */
class CampRulesTest {
    private static final BlockPos C = new BlockPos(100, 64, -200);

    @Test
    void circleFitsWhenCentreDistancePlusRadiusIsWithinTheLimit() {
        assertTrue(CampRules.areaFits(CircleArea.of(100, -200, 24, 60, 70), C, 24), "radius 24 at the centre fits 24");
        assertFalse(CampRules.areaFits(CircleArea.of(100, -200, 25, 60, 70), C, 24), "radius 25 does not");
        assertTrue(CampRules.areaFits(CircleArea.of(110, -200, 14, 60, 70), C, 24), "10 off + 14 = 24 fits");
        assertFalse(CampRules.areaFits(CircleArea.of(110, -200, 15, 60, 70), C, 24), "10 off + 15 = 25 does not");
        assertTrue(CampRules.areaFits(CircleArea.of(100, -200, 25, 60, 70), C, 25), "the limit is a parameter");
    }

    @Test
    void rectangleFitsWhenAllCornersAreWithinTheLimit() {
        // Corner at (15, 20): 25 blocks from the centre.
        assertFalse(CampRules.areaFits(RectArea.of(85, 60, -220, 115, 70, -180), C, 24));
        assertTrue(CampRules.areaFits(RectArea.of(85, 60, -220, 115, 70, -180), C, 25));
        // Corner at (16, 17): 23.3 blocks.
        assertTrue(CampRules.areaFits(RectArea.of(84, 60, -217, 116, 70, -183), C, 24));
        // Off-centre: one far corner is enough to refuse.
        assertFalse(CampRules.areaFits(RectArea.of(100, 60, -200, 125, 70, -199), C, 24));
        assertTrue(CampRules.areaFits(RectArea.of(100, 60, -200, 124, 70, -200), C, 24), "24 straight out fits");
    }

    @Test
    void postsWithinTheRadiusAndTheCount() {
        assertTrue(CampRules.postFits(new BlockPos(124, 10, -200), C, 24), "height does not count");
        assertFalse(CampRules.postFits(new BlockPos(125, 64, -200), C, 24), "25 blocks away");
        assertFalse(CampRules.postFits(new BlockPos(118, 64, -182), C, 24), "diagonal 25.5");
        assertTrue(CampRules.postFits(new BlockPos(116, 64, -183), C, 24), "diagonal 23.3");
        assertTrue(CampRules.roomForPost(0, 2) && CampRules.roomForPost(1, 2));
        assertFalse(CampRules.roomForPost(2, 2), "a third post is refused");
        assertFalse(CampRules.roomForPost(0, 0), "0 allows none");
        assertTrue(CampRules.roomForPost(7, 8));
    }

    @Test
    void routePointsFollowThePostRuleAndACampHasOneRoute() {
        assertTrue(CampRules.routePointFits(new BlockPos(124, 10, -200), C, 24), "on the radius");
        assertFalse(CampRules.routePointFits(new BlockPos(125, 64, -200), C, 24), "just outside");
        assertFalse(CampRules.routePointFits(new BlockPos(118, 64, -182), C, 24), "diagonal 25.5");
        assertTrue(CampRules.routePointFits(new BlockPos(116, 64, -183), C, 24), "diagonal 23.3");
        assertTrue(CampRules.roomForRoute(0));
        assertFalse(CampRules.roomForRoute(1), "a second route is refused");
        assertEquals(1, CampRules.MAX_ROUTES);
    }

    @Test
    void initialAreaIsACircleOfAtMostTwelve() {
        CircleArea a = CampRules.initialArea(C, 24);
        assertEquals(12, a.radius());
        assertEquals(100, a.centerX());
        assertEquals(-200, a.centerZ());
        assertEquals(62, a.minY());
        assertEquals(70, a.maxY());
        assertTrue(a.contains(C.getX(), C.getY(), C.getZ()));
        assertEquals(4, CampRules.initialArea(C, 4).radius(), "a smaller campMaxRadius wins");
        assertEquals(12, CampRules.initialRadius(64));
        assertTrue(CampRules.areaFits(CampRules.initialArea(C, 4), C, 4), "the starting area always fits");
    }
}
