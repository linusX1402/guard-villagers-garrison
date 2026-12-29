package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.map.LandOutline.Seg;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.LandGeometry.Edge;
import io.github.linusx1402.garrison.land.LandGeometry.Side;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class LandOutlineTest {
    @Test
    void edgesOfOneChunkAtOnePixelPerBlock() {
        List<Edge> edges = LandGeometry.outline(Set.of(new ChunkPos(1, 1)));
        List<Seg> segs = LandOutline.segments(edges, 0, 0, 64, 10, 20, 64);
        assertEquals(4, segs.size());
        assertTrue(segs.contains(new Seg(26, 36, 42, 36)), "north edge");
        assertTrue(segs.contains(new Seg(26, 52, 42, 52)), "south edge");
        assertTrue(segs.contains(new Seg(26, 36, 26, 52)), "west edge");
        assertTrue(segs.contains(new Seg(42, 36, 42, 52)), "east edge");
    }

    @Test
    void negativeChunksAndZoom() {
        List<Seg> segs = LandOutline.segments(List.of(new Edge(new ChunkPos(-1, -1), Side.SOUTH)), -16, -16, 32, 0, 0, 64);
        assertEquals(List.of(new Seg(0, 32, 32, 32)), segs);
    }

    @Test
    void whollyOutsideEdgesAreDropped() {
        List<Seg> segs = LandOutline.segments(List.of(new Edge(new ChunkPos(50, 0), Side.NORTH)), 0, 0, 64, 0, 0, 64);
        assertTrue(segs.isEmpty());
    }

    @Test
    void emptyLandHasNoSegments() {
        assertTrue(LandOutline.segments(LandGeometry.outline(Set.of()), 0, 0, 64, 0, 0, 64).isEmpty());
    }

    @Test
    void segmentsAreAxisAlignedAndOrdered() {
        Set<ChunkPos> set = Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(0, 1));
        for (Seg s : LandOutline.segments(LandGeometry.outline(set), -8, -8, 77, 3, 5, 100)) {
            assertTrue(s.x0() <= s.x1() && s.y0() <= s.y1());
            assertTrue(s.x0() == s.x1() || s.y0() == s.y1());
        }
    }

    @Test
    void dashesStayInsideTheSegment() {
        assertEquals(List.of(new Seg(0, 5, 1, 5), new Seg(4, 5, 5, 5), new Seg(8, 5, 9, 5)),
                LandOutline.dashes(new Seg(0, 5, 9, 5), 2, 2));
        assertEquals(List.of(new Seg(3, 0, 3, 1), new Seg(3, 4, 3, 4)), LandOutline.dashes(new Seg(3, 0, 3, 4), 2, 2));
    }
}
