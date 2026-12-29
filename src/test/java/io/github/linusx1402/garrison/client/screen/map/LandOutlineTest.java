package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.map.LandOutline.Rect;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class LandOutlineTest {
    private static final IntUnaryOperator TEN = c -> c * 10;

    private static boolean covered(List<Rect> rects, int x, int y) {
        return rects.stream().anyMatch(r -> x >= r.x0() && x < r.x1() && y >= r.y0() && y < r.y1());
    }

    @Test
    void aSingleChunkIsAClosedFrameInsideItsSquare() {
        List<Rect> rects = LandOutline.of(Set.of(new ChunkPos(-1, 2))).rects(TEN, TEN, 2);
        assertEquals(4, rects.size());
        for (Rect r : rects) assertTrue(r.x0() >= -10 && r.x1() <= 0 && r.y0() >= 20 && r.y1() <= 30, r.toString());
        for (int x : new int[] {-10, -1}) for (int y : new int[] {20, 29}) assertTrue(covered(rects, x, y));
        assertFalse(covered(rects, -5, 25));
    }

    @Test
    void theCornerPixelsOfAnInwardTurnAreFilled() {
        // An L: the chunk (0, 0) has neighbours to the east and south, but nothing diagonally behind them.
        List<Rect> rects = LandOutline.of(Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(0, 1))).rects(TEN, TEN, 2);
        for (int x = 8; x < 10; x++) for (int y = 8; y < 10; y++) assertTrue(covered(rects, x, y), x + "," + y);
        assertFalse(covered(rects, 7, 7));
    }

    @Test
    void allFourInwardTurnsOfAPlusAreFilled() {
        Set<ChunkPos> plus = new HashSet<>(Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(-1, 0), new ChunkPos(0, 1), new ChunkPos(0, -1)));
        List<Rect> rects = LandOutline.of(plus).rects(TEN, TEN, 1);
        for (int x : new int[] {0, 9}) for (int y : new int[] {0, 9}) assertTrue(covered(rects, x, y), x + "," + y);
    }

    @Test
    void aFullSquareHasNoInnerCorners() {
        Set<ChunkPos> square = Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(0, 1), new ChunkPos(1, 1));
        assertEquals(8, LandOutline.of(square).rects(TEN, TEN, 1).size());
    }

    @Test
    void unevenChunkWidthsLeaveNoGap() {
        // 7.5 px per chunk, rounded: neighbouring lines share their end pixel.
        IntUnaryOperator uneven = c -> (int) Math.round(c * 7.5);
        List<Rect> rects = LandOutline.of(Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(2, 0))).rects(uneven, uneven, 1);
        for (int x = 0; x < uneven.applyAsInt(3); x++) assertTrue(covered(rects, x, 0), "x " + x);
    }

    @Test
    void nothingClaimedDrawsNothing() {
        assertTrue(LandOutline.of(Set.of()).isEmpty());
        assertTrue(LandOutline.EMPTY.rects(TEN, TEN, 2).isEmpty());
    }
}
