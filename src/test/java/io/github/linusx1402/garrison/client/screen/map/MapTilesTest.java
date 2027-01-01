package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MapTilesTest {
    @Test
    void boundsAreTheLargestVanillaMap() {
        var p = MapProjection.bounded(0, 0, 100);
        assertEquals(1024, p.halfSize());
        var r = MapTiles.boundsChunks(p);
        assertEquals(-64, r.minX());
        assertEquals(63, r.maxX());
        assertEquals(128 * 128, r.count());
        assertTrue(r.count() <= MapTiles.MAX_TILES);
    }

    @Test
    void boundsGrowWhenTheClaimReachesFarther() {
        assertEquals(1024, MapProjection.bounded(0, 0, 1000).halfSize());
        assertTrue(MapProjection.bounded(0, 0, 1500).halfSize() >= 1500);
    }

    @Test
    void aClaim400BlocksWideFitsTheFirstView() {
        var p = MapProjection.bounded(0, 0, 200);
        var v = p.view(-200, -200, 200, 200, 8, 48);
        assertTrue(v.span() >= 400 && v.minX() <= -200 && v.minX() + v.span() >= 200);
        assertTrue(v.minX() >= p.minX());
    }

    @Test
    void visibleChunksAreCutToTheBounds() {
        var p = MapProjection.bounded(0, 0, 0);
        var r = MapTiles.visible(-5000, -5000, 20000, p);
        assertEquals(MapTiles.boundsChunks(p), r);
        var small = MapTiles.visible(8, 8, 32, p);
        assertEquals(new MapTiles.Range(0, 0, 2, 2), small);
        assertEquals(9, small.count());
    }

    @Test
    void pixelsMapToBlocks() {
        assertEquals(100, MapTiles.blockAt(100, 512, 0));
        assertEquals(300, MapTiles.blockAt(100, 512, 200));
        assertEquals(-1024 + 4 * 3, MapTiles.blockAt(-1024, 2048, 3));
        assertEquals(4.0, MapTiles.blocksPerPixel(2048));
        assertEquals(0.5, MapTiles.blocksPerPixel(256));
    }

    @Test
    void tilesAreSampledNearestToTheMiddleFirst() {
        var keys = List.of(MapTiles.key(5, 5), MapTiles.key(0, 0), MapTiles.key(1, 0), MapTiles.key(-3, 2));
        var order = MapTiles.nearestFirst(keys, 8, 8);
        assertEquals(MapTiles.key(0, 0), order.get(0));
        assertEquals(MapTiles.key(1, 0), order.get(1));
        assertEquals(MapTiles.key(-3, 2), order.get(3).equals(MapTiles.key(5, 5)) ? order.get(2) : order.get(3));
        var k = MapTiles.key(-7, 12);
        assertEquals(-7, MapTiles.keyX(k));
        assertEquals(12, MapTiles.keyZ(k));
    }

    @Test
    void theViewStaysInsideTheBoundsStripOrIsCentred() {
        // strip of 256 px in a 300 px view: centred
        assertEquals(22 - 10, LandMapWidget.clampAxis(10, 256, 300));
        // strip 1000 px, view 300: pushed back when the view would leave it
        assertEquals(-5, LandMapWidget.clampAxis(5, 1000, 300));
        assertEquals(10, LandMapWidget.clampAxis(-710, 1000, 300));
        assertEquals(0, LandMapWidget.clampAxis(-100, 1000, 300));
    }

    @Test
    void leavingTheMapAndComingBackPaintsOnlyWhereItReturns() {
        var own = io.github.linusx1402.garrison.land.LandGeometry.square(new net.minecraft.world.level.ChunkPos(0, 0), 1);
        var s = new LandSelection(own, new net.minecraft.world.level.ChunkPos(0, 0), new net.minecraft.world.level.ChunkPos(1, 0),
                java.util.Set.of(), java.util.Set.of(), 50, true);
        s.paint(LandSelection.Paint.CLAIM, new net.minecraft.world.level.ChunkPos(2, 0));
        // back in at a chunk far away: that chunk is not next to anything, nothing between is marked
        assertEquals(false, s.paint(LandSelection.Paint.CLAIM, new net.minecraft.world.level.ChunkPos(20, 20)));
        assertEquals(1, s.markCount());
    }

    @Test
    void capNeverFallsBelowTheViewAndFarthestKeepsTheNearest() {
        assertEquals(MapTiles.MAX_TILES, MapTiles.cap(10));
        assertEquals(2 * 40000, MapTiles.cap(40000));
        List<Long> keys = List.of(MapTiles.key(0, 0), MapTiles.key(1, 0), MapTiles.key(50, 50), MapTiles.key(-60, 3));
        assertEquals(List.of(), MapTiles.farthest(keys, 4, 8, 8));
        List<Long> drop = MapTiles.farthest(keys, 2, 8, 8);
        assertEquals(2, drop.size());
        assertTrue(drop.contains(MapTiles.key(50, 50)) && drop.contains(MapTiles.key(-60, 3)));
    }
}
