package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class LandShapesTest {
    private static Set<ChunkPos> chunks(int... xz) {
        java.util.HashSet<ChunkPos> s = new java.util.HashSet<>();
        for (int i = 0; i < xz.length; i += 2) s.add(new ChunkPos(xz[i], xz[i + 1]));
        return s;
    }

    @Test
    void oneBlockRectangle() {
        assertEquals(chunks(0, 0), LandShapes.chunksOf(RectArea.of(5, 60, 5, 5, 60, 5)));
        assertEquals(chunks(-1, -1), LandShapes.chunksOf(RectArea.of(-1, 60, -1, -1, 60, -1)));
    }

    @Test
    void rectangleSpansItsBox() {
        assertEquals(chunks(-1, 0, 0, 0, 1, 0), LandShapes.chunksOf(RectArea.of(-5, 60, 2, 20, 70, 3)));
    }

    @Test
    void circleStraddlingFourChunks() {
        // Centred on the corner of chunks (-1,-1),(0,-1),(-1,0),(0,0).
        assertEquals(chunks(-1, -1, 0, -1, -1, 0, 0, 0), LandShapes.chunksOf(CircleArea.of(0, 0, 3, 60, 70)));
    }

    @Test
    void circleTangentToChunkEdgeIsInclusive() {
        // Centre x=8 in chunk 0, radius 8 reaches block 16 = first block of chunk 1? Distance to chunk 1's rectangle is 8.
        assertTrue(LandShapes.chunksOf(CircleArea.of(8, 8, 8, 60, 70)).contains(new ChunkPos(1, 0)));
        assertFalse(LandShapes.chunksOf(CircleArea.of(8, 8, 8, 60, 70)).contains(new ChunkPos(-1, 0)));
        assertTrue(LandShapes.chunksOf(CircleArea.of(8, 8, 9, 60, 70)).contains(new ChunkPos(-1, 0)));
        // One block less no longer touches.
        assertFalse(LandShapes.chunksOf(CircleArea.of(8, 8, 7, 60, 70)).contains(new ChunkPos(1, 0)));
        // Diagonal chunk: corner distance is sqrt(2)*8 > 8.
        assertFalse(LandShapes.chunksOf(CircleArea.of(8, 8, 8, 60, 70)).contains(new ChunkPos(1, 1)));
    }

    @Test
    void negativeCoordinates() {
        assertEquals(chunks(-2, -2), LandShapes.chunksOf(CircleArea.of(-24, -24, 2, 60, 70)));
    }

    @Test
    void insideAndEmptyClaim() {
        RectArea r = RectArea.of(0, 60, 0, 20, 70, 5);
        assertTrue(LandShapes.inside(r, chunks(0, 0, 1, 0)));
        assertFalse(LandShapes.inside(r, chunks(0, 0)));
        assertFalse(LandShapes.inside(r, Set.of()));
        assertTrue(LandShapes.inside(new BlockPos(-1, 64, 16), chunks(-1, 1)));
        assertFalse(LandShapes.inside(new BlockPos(0, 64, 0), Set.of()));
    }

    private static Territory territory(UUID area, UUID post, UUID route) {
        return new Territory(UUID.randomUUID(), "t", UUID.randomUUID(),
                List.of(new AreaEntry(area, RectArea.of(0, 60, 0, 10, 70, 10), "a")),
                List.of(new Post(post, new BlockPos(20, 64, 0))),
                List.of(new PatrolRoute(route, "r", List.of(new BlockPos(1, 64, 1), new BlockPos(1, 64, 40)))));
    }

    @Test
    void territoryChunksAndOutside() {
        UUID a = UUID.randomUUID(), p = UUID.randomUUID(), r = UUID.randomUUID();
        Territory t = territory(a, p, r);
        assertEquals(chunks(0, 0, 1, 0, 0, 2), LandShapes.chunksOf(t));
        assertEquals(List.of(), LandShapes.outside(t, chunks(0, 0, 1, 0, 0, 2)));
        assertEquals(List.of(p), LandShapes.outside(t, chunks(0, 0, 0, 2)));
        assertEquals(List.of(r), LandShapes.outside(t, chunks(0, 0, 1, 0)));
        assertEquals(List.of(a, p, r), LandShapes.outside(t, Set.of()));
        assertTrue(LandShapes.routeOutside(t.routes().get(0), chunks(0, 0)));
        assertFalse(LandShapes.routeOutside(t.routes().get(0), chunks(0, 0, 0, 2)));
    }
}
