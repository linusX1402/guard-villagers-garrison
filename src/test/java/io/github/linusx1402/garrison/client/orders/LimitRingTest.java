package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.rules.CampRules;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** The ring drawn while holding the scroll must be exactly the limit {@link CampRules} enforces. */
class LimitRingTest {
    private static final double LOW_OFFSET = PreviewBuilder.FENCE_LIFT;

    /** The base line of the ring as unit segments (x1, z1, x2, z2), each in a canonical direction. */
    private static Set<List<Integer>> baseUnits(Scene scene, double y) {
        Set<List<Integer>> out = new HashSet<>();
        for (Scene.Line l : scene.lines()) {
            if (Math.abs(l.y1() - (y + LOW_OFFSET)) > 1e-9 || Math.abs(l.y2() - (y + LOW_OFFSET)) > 1e-9) continue;
            int x1 = (int) l.x1(), z1 = (int) l.z1(), x2 = (int) l.x2(), z2 = (int) l.z2();
            int dx = Integer.compare(x2, x1), dz = Integer.compare(z2, z1);
            for (int x = x1, z = z1; x != x2 || z != z2; x += dx, z += dz) out.add(List.of(x, z, x + dx, z + dz));
        }
        return out;
    }

    private static Set<List<Integer>> reference(int cx, int cz, int r, double y) {
        Scene ref = new Scene();
        CellOutline.ring(CellOutline.circleFootprint(cx, cz, r), ref, 1, y + LOW_OFFSET);
        return baseUnits(ref, y);
    }

    @Test
    void ringIsTheBoundaryOfTheCheckedFootprint() {
        Random rnd = new Random(7);
        for (int i = 0; i < 40; i++) {
            int r = 1 + rnd.nextInt(30);
            int cx = rnd.nextInt(2001) - 1000, cz = rnd.nextInt(2001) - 1000;
            Scene s = new Scene();
            PreviewBuilder.limitRing(s, cx, cz, r, 64, PreviewBuilder.LIMIT, cx, cz);
            assertEquals(reference(cx, cz, r, 64), baseUnits(s, 64), "radius " + r);
        }
    }

    @Test
    void postsAreInsideTheRingExactlyWhenTheRuleAccepts() {
        Random rnd = new Random(11);
        for (int i = 0; i < 20_000; i++) {
            int r = 1 + rnd.nextInt(60);
            BlockPos c = new BlockPos(rnd.nextInt(2001) - 1000, 64, rnd.nextInt(2001) - 1000);
            int dx = rnd.nextInt(2 * r + 5) - r - 2, dz = rnd.nextInt(2 * r + 5) - r - 2;
            BlockPos p = c.offset(dx, 0, dz);
            assertEquals(CellOutline.insideDisc(dx, dz, r), CampRules.postFits(p, c, r), "r=" + r + " d=" + dx + "," + dz);
        }
        // Every column just outside a row's last column is rejected, the last column accepted.
        for (int r = 1; r <= 40; r++) {
            BlockPos c = new BlockPos(5, 64, -9);
            for (int dz = -r; dz <= r; dz++) {
                int w = CellOutline.halfWidth(dz, r);
                assertTrue(CampRules.postFits(c.offset(w, 0, dz), c, r));
                assertTrue(CampRules.postFits(c.offset(-w, 0, dz), c, r));
                assertFalse(CampRules.postFits(c.offset(w + 1, 0, dz), c, r));
                assertFalse(CampRules.postFits(c.offset(-w - 1, 0, dz), c, r));
            }
        }
    }

    @Test
    void acceptedAreasLieFullyInsideTheRing() {
        Random rnd = new Random(23);
        int accepted = 0;
        for (int i = 0; i < 20_000; i++) {
            int r = 4 + rnd.nextInt(40);
            BlockPos c = new BlockPos(rnd.nextInt(201) - 100, 64, rnd.nextInt(201) - 100);
            int x1 = c.getX() + rnd.nextInt(2 * r + 1) - r, z1 = c.getZ() + rnd.nextInt(2 * r + 1) - r;
            int x2 = c.getX() + rnd.nextInt(2 * r + 1) - r, z2 = c.getZ() + rnd.nextInt(2 * r + 1) - r;
            RectArea rect = RectArea.of(x1, 60, z1, x2, 70, z2);
            if (CampRules.areaFits(rect, c, r)) {
                accepted++;
                for (int x = rect.minX(); x <= rect.maxX(); x++) {
                    for (int z = rect.minZ(); z <= rect.maxZ(); z++) {
                        assertTrue(CellOutline.insideDisc(x - c.getX(), z - c.getZ(), r), rect + " r=" + r);
                    }
                }
            }
            CircleArea circle = CircleArea.of(x1, z1, 1 + rnd.nextInt(r), 60, 70);
            if (CampRules.areaFits(circle, c, r)) {
                accepted++;
                int cr = circle.radius();
                for (int dx = -cr; dx <= cr; dx++) {
                    for (int dz = -cr; dz <= cr; dz++) {
                        if (!CellOutline.insideDisc(dx, dz, cr)) continue;
                        assertTrue(CellOutline.insideDisc(circle.centerX() + dx - c.getX(), circle.centerZ() + dz - c.getZ(), r),
                                circle + " r=" + r);
                    }
                }
            }
        }
        assertTrue(accepted > 500, "the generator must hit accepted shapes, got " + accepted);
    }

    @Test
    void aBigRingStaysLinearInTheRadius() {
        Scene s = new Scene();
        PreviewBuilder.limitRing(s, 0, 0, 192, 64, PreviewBuilder.LIMIT, 0, 192);
        assertFalse(s.lines().isEmpty());
        assertTrue(s.lines().size() < 4000, "lines: " + s.lines().size());
        Scene all = new Scene();
        PreviewBuilder.limitRing(all, 0, 0, 192, 64, PreviewBuilder.LIMIT, 1e6, 1e6);
        assertTrue(all.isEmpty(), "far away from the player nothing is drawn");
    }

    @Test
    void halfWidthMatchesTheRule() {
        for (int r = 1; r <= 200; r++) {
            for (int dz = -r - 1; dz <= r + 1; dz++) {
                int w = CellOutline.halfWidth(dz, r);
                if (w < 0) {
                    assertFalse(CellOutline.insideDisc(0, dz, r));
                } else {
                    assertTrue(CellOutline.insideDisc(w, dz, r));
                    assertFalse(CellOutline.insideDisc(w + 1, dz, r));
                }
            }
        }
    }

    @Test
    void theFenceFollowsTheGroundAndJoinsAtEveryCorner() {
        PreviewBuilder.Ground slope = (x, z) -> 60 + (x + z) / 4;
        Scene s = new Scene();
        PreviewBuilder.limitRing(s, 0, 0, 10, slope, 64, PreviewBuilder.LIMIT, 0, 0);
        java.util.Map<List<Integer>, java.util.TreeSet<Double>> ends = new java.util.HashMap<>();
        double lowest = Double.MAX_VALUE, highest = -Double.MAX_VALUE;
        for (Scene.Line l : s.lines()) {
            if (l.x1() == l.x2() && l.z1() == l.z2()) continue; // tick
            lowest = Math.min(lowest, Math.min(l.y1(), l.y2()));
            highest = Math.max(highest, Math.max(l.y1(), l.y2()));
            ends.computeIfAbsent(List.of((int) l.x1(), (int) l.z1()), k -> new java.util.TreeSet<>()).add(l.y1());
            ends.computeIfAbsent(List.of((int) l.x2(), (int) l.z2()), k -> new java.util.TreeSet<>()).add(l.y2());
        }
        assertTrue(highest - lowest > 3 + PreviewBuilder.FENCE_HEIGHT, "the fence rises and falls with the ground");
        for (var e : ends.entrySet()) {
            var heights = e.getValue();
            // one base height per corner: its lower line and its upper line (a fence height higher)
            assertEquals(2, heights.size(), "corner " + e.getKey() + " " + heights);
            assertEquals(PreviewBuilder.FENCE_HEIGHT, heights.last() - heights.first(), 1e-9, "corner " + e.getKey());
        }
    }

    @Test
    void unknownGroundFallsBackAndTheEdgeBandIsSymmetric() {
        Scene s = new Scene();
        PreviewBuilder.limitRing(s, 0, 0, 5, (x, z) -> Double.NaN, 70, PreviewBuilder.LIMIT, 0, 0);
        assertFalse(s.lines().isEmpty());
        for (Scene.Line l : s.lines()) assertTrue(l.y1() >= 70.05 - 1e-9);
        BlockPos centre = new BlockPos(0, 64, 0);
        assertTrue(PreviewScenes.nearReachEdge(centre, 192, null, 200.5, 0.5), "8 outside the edge");
        assertTrue(PreviewScenes.nearReachEdge(centre, 192, null, 184.5, 0.5), "8 inside the edge");
        assertFalse(PreviewScenes.nearReachEdge(centre, 192, null, 100.5, 0.5), "far inside");
        assertFalse(PreviewScenes.nearReachEdge(centre, 192, null, 250.5, 0.5), "far outside");
    }
}
