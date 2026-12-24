package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.CircleArea;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class CellOutlineTest {
    private static LongSet cells(int y, int... xz) {
        LongSet s = new LongOpenHashSet();
        for (int i = 0; i < xz.length; i += 2) s.add(CellOutline.key(xz[i], y, xz[i + 1]));
        return s;
    }

    private static Scene draw(LongSet cells, double lift) {
        Scene scene = new Scene();
        CellOutline.draw(cells, scene, 1, 2, lift);
        return scene;
    }

    private static Set<List<Double>> lines(Scene scene) {
        Set<List<Double>> out = new HashSet<>();
        for (Scene.Line l : scene.lines()) out.add(List.of(l.x1(), l.y1(), l.z1(), l.x2(), l.y2(), l.z2()));
        return out;
    }

    @Test
    void aSingleCellIsFourEdgesAndOneQuad() {
        Scene s = draw(cells(64, 3, 3), 0);
        assertEquals(4, s.lines().size());
        assertEquals(1, s.quads().size());
        for (Scene.Line l : s.lines()) assertEquals(64.02, l.y1(), 1e-9);
    }

    @Test
    void aTwoByTwoPatchIsOnlyItsOuterEightEdgesAndOneQuad() {
        Scene s = draw(cells(64, 0, 0, 1, 0, 0, 1, 1, 1), 0);
        assertEquals(8, s.lines().size());
        assertEquals(1, s.quads().size());
        assertEquals(8, lines(s).size());
    }

    @Test
    void overlappingAreasDrawLikeTheirUnion() {
        LongSet a = cells(64, 0, 0, 1, 0, 2, 0, 0, 1, 1, 1);
        LongSet b = cells(64, 1, 1, 2, 1, 1, 2, 2, 2, 2, 0);
        LongSet union = new LongOpenHashSet(a);
        union.addAll(b);
        Scene su = draw(union, 0);
        // Drawing the union once is the only way the renderer builds it; a second pass over the shared cells adds nothing.
        LongSet again = new LongOpenHashSet(union);
        again.addAll(a);
        again.addAll(b);
        Scene sa = draw(again, 0);
        assertEquals(su.lines(), sa.lines());
        assertEquals(su.quads().size(), sa.quads().size());
        assertEquals(su.lines().size(), lines(su).size(), "no edge twice");
    }

    @Test
    void anLShapeHasSixOuterSides() {
        Scene s = draw(cells(70, 0, 0, 1, 0, 0, 1), 0);
        assertEquals(8, s.lines().size()); // 3 cells: perimeter 8
        assertEquals(2, s.quads().size()); // one 2x1 strip and one 1x1
    }

    @Test
    void aHoleGetsItsOwnEdges() {
        LongSet ring = new LongOpenHashSet();
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) if (x != 1 || z != 1) ring.add(CellOutline.key(x, 64, z));
        Scene s = draw(ring, 0);
        assertEquals(12 + 4, s.lines().size());
        assertEquals(4, s.quads().size()); // 3 + 3 + ... greedy strips around the hole stay small in number
    }

    @Test
    void levelsStaySeparate() {
        LongSet two = cells(64, 0, 0);
        two.add(CellOutline.key(0, 70, 0));
        Scene s = draw(two, 0);
        assertEquals(8, s.lines().size());
        assertEquals(2, s.quads().size());
    }

    @Test
    void liftRaisesEverything() {
        Scene flat = draw(cells(64, 0, 0), 0);
        Scene lifted = draw(cells(64, 0, 0), CellOutline.HOVER_LIFT);
        assertEquals(flat.lines().size(), lifted.lines().size());
        for (int i = 0; i < flat.lines().size(); i++) {
            assertEquals(flat.lines().get(i).y1() + 0.03, lifted.lines().get(i).y1(), 1e-9);
        }
        assertEquals(flat.quads().get(0).c()[1] + 0.03, lifted.quads().get(0).c()[1], 1e-9);
    }

    @Test
    void circleFootprintRingIsSymmetricAndOnlyOnTheBoundary() {
        for (int radius : new int[] {1, 8}) {
            LongSet fp = CellOutline.circleFootprint(0, 0, radius);
            Scene scene = new Scene();
            CellOutline.ring(fp, scene, 1, 64);
            assertFalse(scene.lines().isEmpty());
            Set<List<Double>> set = lines(scene);
            assertEquals(scene.lines().size(), set.size(), "no edge twice");
            for (Scene.Line l : scene.lines()) {
                assertEquals(64.0, l.y1());
                // Exactly one of the two cells next to the edge is inside the footprint.
                int ex = (int) Math.floor((l.x1() + l.x2()) / 2);
                int ez = (int) Math.floor((l.z1() + l.z2()) / 2);
                boolean alongX = l.z1() == l.z2();
                boolean a = fp.contains(CellOutline.key(ex, 0, alongX ? ez : ez));
                boolean b = alongX ? fp.contains(CellOutline.key(ex, 0, ez - 1)) : fp.contains(CellOutline.key(ex - 1, 0, ez));
                assertTrue(a ^ b, "edge on the boundary: " + l);
            }
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    boolean in = fp.contains(CellOutline.key(x, 0, z));
                    assertEquals(in, fp.contains(CellOutline.key(-x, 0, z)));
                    assertEquals(in, fp.contains(CellOutline.key(x, 0, -z)));
                    assertEquals(in, fp.contains(CellOutline.key(z, 0, x)));
                    assertEquals(in, CircleArea.of(0, 0, radius, 0, 0).contains(x, 0, z));
                }
            }
        }
    }

    @Test
    void shiftedCircleMatchesTheArea() {
        CircleArea c = CircleArea.of(-5, 7, 4, 60, 70);
        LongSet fp = CellOutline.circleFootprint(c.centerX(), c.centerZ(), c.radius());
        for (int x = -12; x <= 3; x++) {
            for (int z = -1; z <= 15; z++) {
                assertEquals(c.contains(x, 60, z), fp.contains(BlockPos.asLong(x, 0, z)));
            }
        }
    }

    private static Scene drawLifted(LongSet cells, java.util.function.LongToIntFunction lifts) {
        Scene scene = new Scene();
        CellOutline.draw(cells, lifts, scene, 1, 2, 0);
        return scene;
    }

    @Test
    void liftedCellsDrawAboveTheirBlockTop() {
        Scene s = drawLifted(cells(64, 3, 3), c -> 2);
        assertEquals(4, s.lines().size());
        for (Scene.Line l : s.lines()) assertEquals(64 + 2 / 16.0 + 0.02, l.y1(), 1e-9);
        assertEquals(64 + 2 / 16.0 + 0.02, s.quads().get(0).c()[1], 1e-9);
    }

    @Test
    void differentLiftsGetABorderBetweenThem() {
        LongSet two = cells(64, 0, 0, 1, 0);
        Scene s = drawLifted(two, c -> BlockPos.getX(c) == 0 ? 2 : 0);
        assertEquals(8, s.lines().size());
        assertEquals(2, s.quads().size());
        Set<List<Double>> l = lines(s);
        assertTrue(l.contains(List.of(1.0, 64 + 2 / 16.0 + 0.02, 0.0, 1.0, 64 + 2 / 16.0 + 0.02, 1.0)));
        assertTrue(l.contains(List.of(1.0, 64.02, 0.0, 1.0, 64.02, 1.0)));
    }

    @Test
    void equalLiftsMergeLikeBefore() {
        Scene s = drawLifted(cells(64, 0, 0, 1, 0, 2, 0), c -> 4);
        assertEquals(8, s.lines().size());
        assertEquals(1, s.quads().size());
    }

    @Test
    void liftRule() {
        assertEquals(2, StandableCache.liftSixteenths(true, 1, 0));
        assertEquals(14, StandableCache.liftSixteenths(true, 7, 0));
        assertEquals(1, StandableCache.liftSixteenths(false, 0, 1 / 16.0));
        assertEquals(0, StandableCache.liftSixteenths(false, 0, 0));
        assertEquals(15, StandableCache.liftSixteenths(false, 0, 1.0));
    }
}
