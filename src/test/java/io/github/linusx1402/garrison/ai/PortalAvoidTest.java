package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import net.minecraft.world.level.pathfinder.Node;
import org.junit.jupiter.api.Test;

class PortalAvoidTest {
    private static PortalAvoid.Cells portalsAt(int... xyz) {
        return (x, y, z) -> {
            for (int i = 0; i < xyz.length; i += 3) {
                if (xyz[i] == x && xyz[i + 1] == y && xyz[i + 2] == z) return true;
            }
            return false;
        };
    }

    private static Node[] around(int x, int y, int z) {
        return new Node[] {new Node(x + 1, y, z), new Node(x - 1, y, z), new Node(x, y, z + 1), new Node(x, y, z - 1), new Node(x + 1, y, z + 1)};
    }

    private static Set<String> keys(Node[] nodes, int count) {
        Set<String> out = new java.util.HashSet<>();
        for (int i = 0; i < count; i++) out.add(nodes[i].x + "," + nodes[i].z);
        return out;
    }

    @Test
    void ruleAppliesOnlyToGuardsThatAreNotFollowingAPlayer() {
        assertTrue(PortalAvoid.applies(true, true, false));
        assertFalse(PortalAvoid.applies(false, true, false));
        assertFalse(PortalAvoid.applies(true, false, false));
        assertFalse(PortalAvoid.applies(true, true, true));
    }

    @Test
    void portalColumnIsRejectedAtFeetOrHead() {
        Node[] n = around(-1, 0, 0);
        int count = PortalAvoid.filter(n, n.length, new Node(-1, 0, 0), portalsAt(0, 1, 0), 2);
        assertFalse(keys(n, count).contains("0,0"));
        assertTrue(keys(n, count).contains("-2,0"));
    }

    @Test
    void nodeBesidePortalStaysReachableWithRaisedCost() {
        Node[] n = around(-1, 0, 0);
        Node beside = n[0]; // (0,0,0), next to the portal at (1,0,0)
        Node far = n[1];
        far.costMalus = 3.0F;
        beside.costMalus = 2.0F;
        int count = PortalAvoid.filter(n, n.length, new Node(-1, 0, 0), portalsAt(1, 0, 0), 2);
        assertTrue(keys(n, count).contains("0,0"));
        assertEquals(PortalAvoid.NEAR_MALUS, beside.costMalus);
        assertEquals(3.0F, far.costMalus, "far nodes keep their cost");
        PortalAvoid.filter(n, count, new Node(-1, 0, 0), portalsAt(1, 0, 0), 2);
        assertEquals(PortalAvoid.NEAR_MALUS, beside.costMalus, "raising twice does not add up");
        beside.costMalus = 20.0F;
        PortalAvoid.filter(new Node[] {beside}, 1, new Node(-1, 0, 0), portalsAt(1, 0, 0), 2);
        assertEquals(20.0F, beside.costMalus, "never lowered");
    }

    @Test
    void diagonalPastAPortalIsRejected() {
        // Portal at (1,0,0); the diagonal (0,0,0) -> (1,0,1) clips it, the straight move (0,0,0) -> (0,0,1) does not.
        Node[] n = {new Node(1, 0, 1), new Node(0, 0, 1)};
        int count = PortalAvoid.filter(n, n.length, new Node(0, 0, 0), portalsAt(1, 0, 0), 2);
        assertEquals(1, count);
        assertEquals(0, n[0].x);
    }

    @Test
    void standingInAPortalLeadsOut() {
        Node[] n = around(0, 0, 0);
        int count = PortalAvoid.filter(n, n.length, new Node(0, 0, 0), portalsAt(0, 0, 0, 1, 0, 0), 2);
        Set<String> kept = keys(n, count);
        assertFalse(kept.contains("1,0"), "a move into another portal column is refused");
        assertTrue(kept.contains("-1,0") && kept.contains("0,1") && kept.contains("0,-1"));
        assertTrue(kept.contains("1,1"), "diagonal out of a portal is allowed");
    }

    @Test
    void noPortalsKeepsEverything() {
        Node[] n = around(0, 0, 0);
        assertEquals(n.length, PortalAvoid.filter(n, n.length, new Node(0, 0, 0), portalsAt(), 2));
    }

    // Width 2: a node (x, z) covers the cells x..x+1, z..z+1.
    @Test
    void wideBodyIsInAPortalInEachOfItsFourCells() {
        for (int[] cell : new int[][] {{0, 0}, {1, 0}, {0, 1}, {1, 1}}) {
            assertTrue(PortalAvoid.inPortal(portalsAt(cell[0], 0, cell[1]), 0, 0, 0, 2, 2), "cell " + cell[0] + "," + cell[1]);
        }
        assertFalse(PortalAvoid.inPortal(portalsAt(2, 0, 0), 0, 0, 0, 2, 2));
    }

    @Test
    void wideBodyIsNearAPortalJustOutsideEachSideButNotAtTheCorners() {
        for (int[] cell : new int[][] {{-1, 0}, {-1, 1}, {2, 0}, {2, 1}, {0, -1}, {1, -1}, {0, 2}, {1, 2}}) {
            assertTrue(PortalAvoid.nearPortal(portalsAt(cell[0], 0, cell[1]), 0, 0, 0, 2, 2), "cell " + cell[0] + "," + cell[1]);
            assertFalse(PortalAvoid.inPortal(portalsAt(cell[0], 0, cell[1]), 0, 0, 0, 2, 2));
        }
        for (int[] corner : new int[][] {{-1, -1}, {2, -1}, {-1, 2}, {2, 2}, {3, 0}, {0, 3}}) {
            assertFalse(PortalAvoid.nearPortal(portalsAt(corner[0], 0, corner[1]), 0, 0, 0, 2, 2), "corner " + corner[0] + "," + corner[1]);
        }
    }

    @Test
    void wideBodyNodeNorthAndWestOfAPortalIsRefused() {
        // Portal at (5,0,5). A horse at node (4,0,5) covers x 4..5: in the portal. At (3,0,5) it only touches the portal's side.
        Node west = new Node(4, 0, 5);
        Node westNear = new Node(3, 0, 5);
        assertEquals(0, PortalAvoid.filter(new Node[] {west}, 1, new Node(3, 0, 5), portalsAt(5, 0, 5), 2, 2));
        assertEquals(1, PortalAvoid.filter(new Node[] {westNear}, 1, new Node(2, 0, 5), portalsAt(5, 0, 5), 2, 2));
        assertEquals(PortalAvoid.NEAR_MALUS, westNear.costMalus);
        Node north = new Node(5, 0, 4);
        Node northNear = new Node(5, 0, 3);
        assertEquals(0, PortalAvoid.filter(new Node[] {north}, 1, new Node(5, 0, 3), portalsAt(5, 0, 5), 2, 2));
        assertEquals(1, PortalAvoid.filter(new Node[] {northNear}, 1, new Node(5, 0, 2), portalsAt(5, 0, 5), 2, 2));
        assertEquals(PortalAvoid.NEAR_MALUS, northNear.costMalus);
    }

    @Test
    void wideBodyDiagonalChecksItsFootprintAtBothSidePositions() {
        // Portal at (2,0,0): the side position (1,0,0) of the move (0,0,0) -> (1,0,1) covers x 1..2 and holds it.
        Node[] n = {new Node(1, 0, 1)};
        assertEquals(0, PortalAvoid.filter(n, 1, new Node(0, 0, 0), portalsAt(2, 0, 0), 2, 2));
        Node[] one = {new Node(1, 0, 1)};
        assertEquals(1, PortalAvoid.filter(one, 1, new Node(0, 0, 0), portalsAt(2, 0, 0), 2, 1), "width 1 is unchanged");
    }

    @Test
    void wideBodyThatStandsInAPortalCanWalkOutButNotDeeper() {
        // Portals at (0,0,0) and (1,0,0); from (-1,0,0) the footprint holds one of them.
        Node[] n = {new Node(0, 0, 0), new Node(-2, 0, 0)};
        int count = PortalAvoid.filter(n, n.length, new Node(-1, 0, 0), portalsAt(0, 0, 0, 1, 0, 0), 2, 2);
        assertEquals(1, count, "a step that holds more portal is refused");
        assertEquals(-2, n[0].x);
        // From (0,0,0) (two portal columns) the step to (-1,0,0) holds one: allowed.
        Node[] out = {new Node(-1, 0, 0)};
        assertEquals(1, PortalAvoid.filter(out, 1, new Node(0, 0, 0), portalsAt(0, 0, 0, 1, 0, 0), 2, 2));
    }

    // Box test, a mob 0.6 wide and 1.9 high standing at (0.5, 0, 0.5) in cell (0,0,0); stepping 0.35.
    private static boolean step(PortalAvoid.Cells cells, double cx, double cz, double dirX, double dirZ) {
        return PortalAvoid.stepsIntoPortal(cells, cx - 0.3, 0, cz - 0.3, cx + 0.3, 1.9, cz + 0.3, dirX, dirZ, PortalAvoid.STEP_LOOKAHEAD);
    }

    @Test
    void stepIsRefusedInAllFourDirectionsWhenTheBodyWouldReachAPortal() {
        // Body x 0.2..0.8; one step of 0.35 reaches 1.15 / -0.15: the next cell.
        assertTrue(step(portalsAt(1, 0, 0), 0.5, 0.5, 1, 0));
        assertTrue(step(portalsAt(-1, 0, 0), 0.5, 0.5, -1, 0));
        assertTrue(step(portalsAt(0, 0, 1), 0.5, 0.5, 0, 1));
        assertTrue(step(portalsAt(0, 1, -1), 0.5, 0.5, 0, -1), "a portal at head height counts");
        assertFalse(step(portalsAt(0, 3, 1), 0.5, 0.5, 0, 1), "a portal above the head does not");
    }

    @Test
    void stepIsAllowedWhenTheBodyStaysShortOfThePortalOrMovesAway() {
        assertFalse(step(portalsAt(2, 0, 0), 0.5, 0.5, 1, 0), "two cells away: 1.15 is still in cell 1");
        assertFalse(step(portalsAt(1, 0, 0), 0.5, 0.5, -1, 0), "moving away");
        assertFalse(step(portalsAt(1, 0, 0), 0.5, 0.5, 0, 1), "moving sideways along the portal");
        assertFalse(step(portalsAt(1, 0, 0), 0.5, 0.5, 0, 0), "no direction, no step");
    }

    @Test
    void stepFromInsideAPortalIsAlwaysAllowed() {
        assertFalse(step(portalsAt(0, 0, 0, 1, 0, 0), 0.5, 0.5, 1, 0));
        assertFalse(step(portalsAt(0, 0, 0), 0.5, 0.5, -1, 0));
    }

    @Test
    void lookaheadCoversTheSlideAfterTheInputStops() {
        double plain = 0.6 * 0.91;
        assertEquals(0.35, PortalAvoid.lookahead(0, 0.0, plain), 1.0E-9, "never below the base distance");
        // Guard backing off steadily: speed 0.125, velocity 0.275 along the step: (0.275 + 0.125) / 0.454 = 0.88.
        assertEquals(0.4 / (1 - plain), PortalAvoid.lookahead(0.275, 0.125, plain), 1.0E-9);
        assertTrue(PortalAvoid.lookahead(0.275, 0.125, plain) > 0.275 + 0.33, "more than a step plus the slide");
        assertEquals(PortalAvoid.lookahead(0, 0.125, plain), PortalAvoid.lookahead(-0.3, 0.125, plain), 1.0E-9, "moving away counts as standing");
        assertTrue(PortalAvoid.lookahead(0.275, 0.125, 0.98 * 0.91) > PortalAvoid.lookahead(0.275, 0.125, plain), "ice slides further");
    }

    @Test
    void aLongerLookaheadStopsAtAFartherPortal() {
        double far = PortalAvoid.lookahead(0.5, 0.2, 0.6 * 0.91); // about 1.54: body edge 0.8 reaches 2.34, cell 2
        assertTrue(PortalAvoid.stepsIntoPortal(portalsAt(2, 0, 0), 0.2, 0, 0.2, 0.8, 1.9, 0.8, 1, 0, far));
        assertFalse(PortalAvoid.stepsIntoPortal(portalsAt(2, 0, 0), 0.2, 0, 0.2, 0.8, 1.9, 0.8, 1, 0, PortalAvoid.STEP_LOOKAHEAD));
    }

    @Test
    void aLongStepOnIceDoesNotSkipOverAPortal() {
        double ice = PortalAvoid.lookahead(0.275, 0.125, 0.98 * 0.91); // about 3.7: the end of the step is far past cell 1
        assertTrue(PortalAvoid.stepsIntoPortal(portalsAt(1, 0, 0), 0.2, 0, 0.2, 0.8, 1.9, 0.8, 1, 0, ice));
        assertFalse(PortalAvoid.stepsIntoPortal(portalsAt(1, 0, 0), 0.2, 0, 0.2, 0.8, 1.9, 0.8, -1, 0, ice), "away from it is free");
    }

    @Test
    void stepDiagonalCatchesACornerCell() {
        assertTrue(step(portalsAt(1, 0, 1), 0.5, 0.5, 1, 1));
    }
}
