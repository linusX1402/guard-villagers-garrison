package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.land.LandGeometry.Edge;
import io.github.linusx1402.garrison.land.LandGeometry.Side;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class LandGeometryTest {
    private static ChunkPos c(int x, int z) {
        return new ChunkPos(x, z);
    }

    private static Set<ChunkPos> set(int... xz) {
        Set<ChunkPos> s = new HashSet<>();
        for (int i = 0; i < xz.length; i += 2) s.add(c(xz[i], xz[i + 1]));
        return s;
    }

    private static Set<ChunkPos> rect(int x0, int z0, int x1, int z1) {
        Set<ChunkPos> s = new HashSet<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) s.add(c(x, z));
        return s;
    }

    @Test
    void connectedBasics() {
        assertTrue(LandGeometry.connected(Set.of()));
        assertTrue(LandGeometry.connected(set(5, 5)));
        assertTrue(LandGeometry.connected(set(0, 0, 1, 0, 1, 1)));
        assertFalse(LandGeometry.connected(set(0, 0, 1, 1)), "diagonal touching is not connected");
        assertFalse(LandGeometry.connected(set(0, 0, 2, 0)));
        assertTrue(LandGeometry.connected(set(-1, -1, -1, 0, 0, 0)));
    }

    @Test
    void componentOfChunk() {
        Set<ChunkPos> s = set(0, 0, 1, 0, 5, 5);
        assertEquals(set(0, 0, 1, 0), LandGeometry.component(s, c(1, 0)));
        assertEquals(set(5, 5), LandGeometry.component(s, c(5, 5)));
        assertTrue(LandGeometry.component(s, c(9, 9)).isEmpty());
        assertTrue(LandGeometry.component(Set.of(), c(0, 0)).isEmpty());
    }

    @Test
    void paddingIsEightNeighbourRingWithoutTheClaim() {
        Set<ChunkPos> single = set(0, 0);
        Set<ChunkPos> ring = LandGeometry.padding(single);
        assertEquals(8, ring.size());
        assertFalse(ring.contains(c(0, 0)));
        assertTrue(ring.contains(c(1, 1)));
        assertTrue(LandGeometry.padding(Set.of()).isEmpty());
        assertEquals(8, LandGeometry.padding(set(-1, -1)).size());
    }

    @Test
    void paddingOfLShape() {
        // L: (0,0) (1,0) (0,1): 4x4 box = 16, minus 3 members, minus the far corner (2,2) = 12.
        Set<ChunkPos> l = set(0, 0, 1, 0, 0, 1);
        Set<ChunkPos> ring = LandGeometry.padding(l);
        assertEquals(12, ring.size());
        assertFalse(ring.contains(c(2, 2)));
        assertTrue(ring.contains(c(1, 1)), "the inner corner of the L is padding");
        assertFalse(ring.contains(c(0, 0)));
    }

    @Test
    void inPaddingOrClaim() {
        Set<ChunkPos> s = set(0, 0);
        assertTrue(LandGeometry.inPaddingOrClaim(s, c(0, 0)));
        assertTrue(LandGeometry.inPaddingOrClaim(s, c(-1, -1)));
        assertTrue(LandGeometry.inPaddingOrClaim(s, c(1, 0)));
        assertFalse(LandGeometry.inPaddingOrClaim(s, c(2, 0)));
        assertFalse(LandGeometry.inPaddingOrClaim(Set.of(), c(0, 0)));
    }

    @Test
    void squareAndDilate() {
        assertEquals(1, LandGeometry.square(c(3, 3), 0).size());
        Set<ChunkPos> sq = LandGeometry.square(c(-2, -3), 1);
        assertEquals(9, sq.size());
        assertTrue(sq.contains(c(-3, -4)) && sq.contains(c(-1, -2)));
        assertEquals(25, LandGeometry.dilate(sq).size());
        assertTrue(LandGeometry.dilate(Set.of()).isEmpty());
    }

    @Test
    void fillHolesClosesARing() {
        Set<ChunkPos> ring = rect(0, 0, 4, 4);
        ring.removeAll(rect(1, 1, 3, 3));
        assertEquals(16, ring.size());
        assertEquals(rect(0, 0, 4, 4), LandGeometry.fillHoles(ring));
    }

    @Test
    void fillHolesKeepsOpenCShapeOpen() {
        Set<ChunkPos> cShape = rect(0, 0, 4, 4);
        cShape.removeAll(rect(1, 1, 3, 3));
        cShape.remove(c(2, 0)); // gap in the wall: the inside is reachable
        assertEquals(cShape, LandGeometry.fillHoles(cShape));
    }

    @Test
    void fillHolesDiagonalWallSeals() {
        // The flood is 4-neighbour: it cannot slip between diagonal chunks, so the centre is a hole.
        Set<ChunkPos> diamond = set(1, 0, 0, 1, 2, 1, 1, 2);
        assertEquals(set(1, 0, 0, 1, 2, 1, 1, 2, 1, 1), LandGeometry.fillHoles(diamond));
        assertTrue(LandGeometry.fillHoles(Set.of()).isEmpty());
        assertEquals(set(-3, -3), LandGeometry.fillHoles(set(-3, -3)));
    }

    @Test
    void bridgeJoinsTwoFarComponentsWithAStraightPath() {
        Set<ChunkPos> s = set(0, 0, 5, 0);
        Set<ChunkPos> out = LandGeometry.bridge(s, c(0, 0), x -> false);
        assertEquals(rect(0, 0, 5, 0), out);
        assertTrue(LandGeometry.connected(out));
    }

    @Test
    void bridgeNegativeCoordinatesAndAnchorChoosesMain() {
        Set<ChunkPos> s = set(-10, -10, -10, -9, -3, -9);
        Set<ChunkPos> out = LandGeometry.bridge(s, c(-3, -9), x -> false);
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.containsAll(s));
        // Shortest path: Manhattan distance 7 -> 6 chunks between, so 3 + 6 chunks.
        assertEquals(3 + 6, out.size());
    }

    @Test
    void bridgeWithoutAnchorUsesLargestComponent() {
        Set<ChunkPos> s = set(0, 0, 10, 0, 11, 0, 12, 0);
        Set<ChunkPos> out = LandGeometry.bridge(s, c(99, 99), x -> false);
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.containsAll(s));
    }

    @Test
    void bridgeEmptyAndSingle() {
        assertTrue(LandGeometry.bridge(Set.of(), c(0, 0), x -> false).isEmpty());
        assertEquals(set(2, 2), LandGeometry.bridge(set(2, 2), c(2, 2), x -> false));
    }

    @Test
    void bridgeGoesAroundBlockedWall() {
        Set<ChunkPos> s = set(0, 0, 4, 0);
        Set<ChunkPos> wall = rect(2, -2, 2, 2);
        Set<ChunkPos> out = LandGeometry.bridge(s, c(0, 0), wall::contains);
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.containsAll(s));
        for (ChunkPos w : wall) assertFalse(out.contains(w));
        assertTrue(out.size() > 5);
    }

    @Test
    void bridgeDropsComponentWithNoPath() {
        Set<ChunkPos> s = set(0, 0, 5, 5);
        // Enclose (5,5) completely with blocked chunks.
        Set<ChunkPos> blocked = LandGeometry.padding(set(5, 5));
        Set<ChunkPos> out = LandGeometry.bridge(s, c(0, 0), blocked::contains);
        assertEquals(set(0, 0), out);
    }

    @Test
    void bridgeDropsOnlyTheCutOffComponent() {
        Set<ChunkPos> s = set(0, 0, 3, 0, 20, 20);
        Set<ChunkPos> blocked = LandGeometry.padding(set(20, 20));
        Set<ChunkPos> out = LandGeometry.bridge(s, c(0, 0), blocked::contains);
        assertEquals(rect(0, 0, 3, 0), out);
    }

    @Test
    void bridgeIsDeterministicOnShuffledInput() {
        List<ChunkPos> base = new ArrayList<>(set(0, 0, 6, 1, -4, 5, 3, -6, 8, 8, 2, 2));
        Set<ChunkPos> wall = rect(3, 0, 3, 3);
        Set<ChunkPos> expected = LandGeometry.bridge(new LinkedHashSet<>(base), c(0, 0), wall::contains);
        Random rnd = new Random(42);
        for (int i = 0; i < 20; i++) {
            Collections.shuffle(base, rnd);
            assertEquals(expected, LandGeometry.bridge(new LinkedHashSet<>(base), c(0, 0), wall::contains));
        }
    }

    @Test
    void minimalJoinConnectsRequiredToCentre() {
        ChunkPos centre = c(10, -10);
        Set<ChunkPos> out = LandGeometry.minimalJoin(centre, List.of(c(14, -10), c(10, -15)), x -> false);
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.containsAll(LandGeometry.square(centre, 1)));
        assertTrue(out.contains(c(14, -10)) && out.contains(c(10, -15)));
    }

    @Test
    void minimalJoinWithoutRequiredIsThe3x3() {
        assertEquals(LandGeometry.square(c(0, 0), 1), LandGeometry.minimalJoin(c(0, 0), List.of(), x -> false));
    }

    @Test
    void minimalJoinAvoidsBlocked() {
        Set<ChunkPos> wall = rect(3, -3, 3, 3);
        Set<ChunkPos> out = LandGeometry.minimalJoin(c(0, 0), List.of(c(5, 0)), wall::contains);
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.contains(c(5, 0)));
        for (ChunkPos w : wall) assertFalse(out.contains(w));
    }

    @Test
    void splitsDumbbellMiddle() {
        Set<ChunkPos> dumbbell = set(0, 0, 1, 0, 2, 0, 3, 0, 4, 0);
        assertTrue(LandGeometry.splits(dumbbell, set(2, 0)));
        assertFalse(LandGeometry.splits(dumbbell, set(0, 0)));
        assertFalse(LandGeometry.splits(dumbbell, set(4, 0)));
    }

    @Test
    void splitsEmptyResultAndNegative() {
        Set<ChunkPos> s = set(-1, -1, -1, 0);
        assertFalse(LandGeometry.splits(s, s), "releasing everything leaves nothing, which is not a split");
        assertFalse(LandGeometry.splits(s, Set.of()));
        assertFalse(LandGeometry.splits(Set.of(), Set.of()));
        // Releasing a chunk that is not in the set changes nothing.
        assertFalse(LandGeometry.splits(s, set(7, 7)));
    }

    @Test
    void outlineOf3x3Has12Edges() {
        List<Edge> edges = LandGeometry.outline(rect(0, 0, 2, 2));
        assertEquals(12, edges.size());
        assertTrue(edges.contains(new Edge(c(0, 0), Side.NORTH)));
        assertTrue(edges.contains(new Edge(c(0, 0), Side.WEST)));
        assertFalse(edges.contains(new Edge(c(1, 1), Side.NORTH)));
    }

    @Test
    void outlineSingleEmptyAndNegative() {
        assertEquals(4, LandGeometry.outline(set(-5, -5)).size());
        assertTrue(LandGeometry.outline(Set.of()).isEmpty());
        // Two chunks side by side share an edge: 4 + 4 - 2.
        assertEquals(6, LandGeometry.outline(set(-1, 0, 0, 0)).size());
    }

    @Test
    void outlineIsSorted() {
        List<Edge> edges = LandGeometry.outline(set(1, 0, 0, 0));
        assertEquals(new Edge(c(0, 0), Side.NORTH), edges.get(0));
        assertEquals(new Edge(c(0, 0), Side.SOUTH), edges.get(1));
        assertEquals(new Edge(c(0, 0), Side.WEST), edges.get(2));
        assertEquals(new Edge(c(1, 0), Side.NORTH), edges.get(3));
        assertEquals(6, edges.size());
    }

    @Test
    void ofBlockPosUsesFloorShift() {
        assertEquals(c(0, 0), LandGeometry.of(new BlockPos(15, 64, 0)));
        assertEquals(c(1, -1), LandGeometry.of(new BlockPos(16, 64, -1)));
        assertEquals(c(-1, -2), LandGeometry.of(new BlockPos(-1, 64, -17)));
    }

    @Test
    void keepCentrePart() {
        Set<ChunkPos> s = set(0, 0, 1, 0, 5, 5);
        assertEquals(set(0, 0, 1, 0), LandGeometry.keepCentrePart(s, c(0, 0)));
        assertTrue(LandGeometry.keepCentrePart(s, c(3, 3)).isEmpty());
    }

    @Test
    void initialClaimSquareMinusBlocked() {
        assertEquals(25, LandGeometry.initialClaim(c(0, 0), 2, x -> false).size());
        assertEquals(9, LandGeometry.initialClaim(c(-7, -7), 1, x -> false).size());
    }

    @Test
    void initialClaimKeepsCentrePartOnly() {
        // Blocking the whole middle column splits the square; only the centre side stays.
        Set<ChunkPos> wall = rect(1, -1, 1, 1);
        Set<ChunkPos> out = LandGeometry.initialClaim(c(0, 0), 2, wall::contains);
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.contains(c(0, 0)));
        for (ChunkPos w : wall) assertFalse(out.contains(w));
    }

    @Test
    void initialClaimCentreBlockedIsEmpty() {
        assertTrue(LandGeometry.initialClaim(c(0, 0), 1, x -> x.equals(c(0, 0))).isEmpty());
    }

    @Test
    @Timeout(5)
    void largeSetsAreFast() {
        Set<ChunkPos> big = rect(-6, -6, 5, 5); // 144 chunks
        assertEquals(144, big.size());
        assertTrue(LandGeometry.connected(big));
        assertEquals(52, LandGeometry.padding(big).size());
        assertEquals(rect(-7, -7, 6, 6), LandGeometry.dilate(big));
        assertEquals(big, LandGeometry.fillHoles(big));
        assertEquals(48, LandGeometry.outline(big).size());
        // A scatter of single chunks to bridge.
        Set<ChunkPos> scatter = new HashSet<>();
        for (int i = 0; i < 12; i++) scatter.add(c(i * 4, (i % 3) * 5));
        Set<ChunkPos> joined = LandGeometry.bridge(scatter, c(0, 0), x -> false);
        assertTrue(LandGeometry.connected(joined));
        assertTrue(joined.containsAll(scatter));
    }
}
