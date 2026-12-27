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
    void portalInFeetOrHeadRejectsTheNode() {
        Node[] n = around(-1, 0, 0);
        // Portal at head height of (1,*,0): the column (0,*,0) is beside it, (-2,*,0) is clear.
        int count = PortalAvoid.filter(n, n.length, new Node(-1, 0, 0), portalsAt(1, 1, 0), 2);
        Set<String> kept = keys(n, count);
        assertFalse(kept.contains("0,0"));
        assertTrue(kept.contains("-2,0"));
        assertTrue(kept.contains("0,1"));
    }

    @Test
    void ringKeepsADiagonalCutAwayFromThePortalCorner() {
        // Portal at (1,0,1): moving to (1,0,0) or (0,0,1) passes beside it.
        Node[] n = around(0, 0, 0);
        int count = PortalAvoid.filter(n, n.length, new Node(0, 0, 0), portalsAt(1, 0, 1), 2);
        assertFalse(keys(n, count).contains("1,0"));
        assertFalse(keys(n, count).contains("0,1"));
    }

    @Test
    void standingInAPortalALeadsOut() {
        Node start = new Node(0, 0, 0);
        Node[] n = around(0, 0, 0);
        // The guard stands in a portal at (0,0,0); the one at (1,0,0) is entered by a move, the others lead away.
        int count = PortalAvoid.filter(n, n.length, start, portalsAt(0, 0, 0, 1, 0, 0), 2);
        Set<String> kept = keys(n, count);
        assertEquals(4, count);
        assertFalse(kept.contains("1,0"), "a move into another portal column is still refused");
        assertTrue(kept.contains("-1,0") && kept.contains("0,1") && kept.contains("0,-1"));
    }

    @Test
    void noPortalsKeepsEverything() {
        Node[] n = around(0, 0, 0);
        assertEquals(n.length, PortalAvoid.filter(n, n.length, new Node(0, 0, 0), portalsAt(), 2));
    }
}
