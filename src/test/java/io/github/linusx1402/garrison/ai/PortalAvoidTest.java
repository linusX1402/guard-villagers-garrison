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
}
