package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.land.LandGeometry;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

/** The claim border scene: which edges are drawn, the padding band, the distance limit and the edge cap. */
class LandBorderSceneTest {
    private static final PreviewBuilder.Ground FLAT = (x, z) -> 64;
    private static final int PIECES = 16 / LandBorderScene.PIECE;

    private static long count(List<LandBorderScene.Chosen> l, boolean padding) {
        return l.stream().filter(c -> c.padding() == padding).count();
    }

    @Test
    void oneChunkHasFourWallsAndAPaddingRing() {
        Set<ChunkPos> claim = Set.of(new ChunkPos(0, 0));
        var chosen = LandBorderScene.choose(claim, 8, 8);
        assertEquals(4, count(chosen, false));
        assertEquals(12, count(chosen, true), "the 3x3 around it has 12 outer sides");
    }

    @Test
    void threeByThreeHasTwelveWalls() {
        var chosen = LandBorderScene.choose(LandGeometry.square(new ChunkPos(0, 0), 1), 8, 8);
        assertEquals(12, count(chosen, false));
        assertEquals(20, count(chosen, true));
        var built = LandBorderScene.build(LandGeometry.square(new ChunkPos(0, 0), 1), 8, 8, FLAT, 64);
        assertTrue(built.complete());
        assertEquals(12 * PIECES, built.scene().quads().size(), "one wall quad per piece, none for the padding");
        assertEquals(12 * PIECES * 2 + 20 * PIECES, built.scene().lines().size());
    }

    @Test
    void anInnerCornerAddsTheEdgesOfTheNotch() {
        // 2x2 block missing one chunk: an L of 3 chunks has 8 sides (a 2x2 square has 8 too, the notch only moves them)
        Set<ChunkPos> l = Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(0, 1));
        var chosen = LandBorderScene.choose(l, 16, 16);
        assertEquals(8, count(chosen, false));
        long facingTheNotch = chosen.stream().filter(c -> !c.padding()
                && ((c.edge().chunk().equals(new ChunkPos(1, 0)) && c.edge().side() == LandGeometry.Side.SOUTH)
                || (c.edge().chunk().equals(new ChunkPos(0, 1)) && c.edge().side() == LandGeometry.Side.EAST))).count();
        assertEquals(2, facingTheNotch);
        // padding follows the notch: the missing chunk lies inside the dilated set, so no padding side faces it
        assertTrue(chosen.stream().noneMatch(c -> c.padding() && c.edge().chunk().equals(new ChunkPos(1, 1))));
    }

    @Test
    void edgesBeyondTheRangeAreDropped() {
        Set<ChunkPos> claim = Set.of(new ChunkPos(0, 0));
        // 8 + 48 = 56: the east wall at x=16 is 40 away from x=56, the west wall at x=0 is 56 away
        var chosen = LandBorderScene.choose(claim, 56, 8);
        assertTrue(chosen.stream().anyMatch(c -> !c.padding() && c.edge().side() == LandGeometry.Side.EAST));
        assertTrue(chosen.stream().noneMatch(c -> !c.padding() && c.edge().side() == LandGeometry.Side.WEST));
        assertTrue(chosen.stream().allMatch(c -> c.distance() <= LandBorderScene.RANGE));
        assertTrue(LandBorderScene.choose(claim, 500, 500).isEmpty());
    }

    @Test
    void theCapKeepsTheNearestEdges() {
        Set<ChunkPos> claim = LandGeometry.square(new ChunkPos(0, 0), 1);
        var all = LandBorderScene.choose(claim, 8, 8);
        var capped = LandBorderScene.choose(claim, 8, 8, 10);
        assertEquals(10, capped.size());
        assertEquals(all.subList(0, 10), capped, "the farthest are dropped, the order stays nearest first");
        for (int i = 1; i < all.size(); i++) assertTrue(all.get(i - 1).distance() <= all.get(i).distance());
        assertTrue(capped.get(9).distance() <= all.get(10).distance());
        assertEquals(LandBorderScene.MAX_EDGES, 512);
        // with the real cap a dense, wide claim never draws more than 512 sides
        Set<ChunkPos> wide = LandGeometry.square(new ChunkPos(0, 0), 8);
        assertTrue(LandBorderScene.choose(wide, 8, 8).size() <= LandBorderScene.MAX_EDGES);
    }

    @Test
    void anEmptyClaimDrawsNothing() {
        var built = LandBorderScene.build(Set.of(), 0, 0, FLAT, 64);
        assertTrue(built.scene().isEmpty());
        assertTrue(built.complete());
    }

    @Test
    void theWallFollowsTheGroundAndUnknownGroundUsesTheFallback() {
        Set<ChunkPos> claim = Set.of(new ChunkPos(0, 0));
        var hill = LandBorderScene.build(claim, 8, 8, (x, z) -> x < 8 ? 70 : 60, 64);
        assertTrue(hill.complete());
        double lo = Double.MAX_VALUE;
        double hi = -Double.MAX_VALUE;
        for (Scene.Line l : hill.scene().lines()) {
            lo = Math.min(lo, l.y1());
            hi = Math.max(hi, l.y1());
        }
        assertTrue(hi - lo > 10, "valley and hill: the border is not at one height");
        var unknown = LandBorderScene.build(claim, 8, 8, (x, z) -> Double.NaN, 64);
        assertFalse(unknown.complete());
        assertFalse(unknown.scene().isEmpty());
    }
}
