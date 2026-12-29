package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class ClaimWalkTest {
    private static Set<ChunkPos> square() {
        return LandGeometry.square(new ChunkPos(0, 0), 1);
    }

    /** An L: the column x = 0 from z = 0 to 3 and the row z = 3 from x = 0 to 3. */
    private static Set<ChunkPos> ell() {
        Set<ChunkPos> s = new HashSet<>();
        for (int i = 0; i <= 3; i++) {
            s.add(new ChunkPos(0, i));
            s.add(new ChunkPos(i, 3));
        }
        return s;
    }

    @Test
    void insideTheClaimIsZero() {
        assertEquals(0, ClaimWalk.distanceToClaim(new BlockPos(-16, 70, 31), square()));
        assertEquals(0, ClaimWalk.distanceToClaim(new BlockPos(0, 70, 0), square()));
    }

    @Test
    void outsideCountsFromTheEdge() {
        // The square covers blocks -16..31; 40 is 9 blocks past its east edge.
        assertEquals(9, ClaimWalk.distanceToClaim(new BlockPos(40, 70, 0), square()), 1e-9);
        // Diagonal: 3 and 4 blocks past the corner.
        assertEquals(5, ClaimWalk.distanceToClaim(new BlockPos(34, 70, 35), square()), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, ClaimWalk.distanceToClaim(BlockPos.ZERO, Set.of()));
    }

    @Test
    void lShapeIsMeasuredToTheNearestArm() {
        // Block (40, 20) lies in the empty inner corner (chunk 2,1): 25 blocks from the column chunk (0,1), 28 from the row chunk (2,3).
        assertEquals(25, ClaimWalk.distanceToClaim(new BlockPos(40, 70, 20), ell()), 1e-9);
        assertEquals(0, ClaimWalk.distanceToClaim(new BlockPos(40, 70, 50), ell()));
        // A bounding box would call (40, 20) inside; the claim does not.
        assertTrue(ClaimWalk.distanceToClaim(new BlockPos(40, 70, 20), ell()) > 0);
    }

    @Test
    void nearestChunkOfAnL() {
        assertEquals(Optional.of(new ChunkPos(0, 1)), ClaimWalk.nearestChunk(new BlockPos(40, 70, 20), ell()));
        assertEquals(Optional.of(new ChunkPos(2, 3)), ClaimWalk.nearestChunk(new BlockPos(40, 70, 50), ell()));
        assertTrue(ClaimWalk.nearestChunk(BlockPos.ZERO, Set.of()).isEmpty());
    }

    @Test
    void pickOnlyLoadedChunks() {
        Set<ChunkPos> claim = ell();
        Set<ChunkPos> loaded = Set.of(new ChunkPos(2, 3));
        RandomSource random = RandomSource.create(5);
        int hits = 0;
        for (int i = 0; i < 500; i++) {
            Optional<ChunkPos> picked = ClaimWalk.pickChunk(claim, random, loaded::contains);
            if (picked.isPresent()) {
                assertEquals(new ChunkPos(2, 3), picked.get());
                hits++;
            }
        }
        assertTrue(hits > 0, "a loaded chunk is found now and then");
        assertTrue(ClaimWalk.pickChunk(claim, random, c -> false).isEmpty());
        assertTrue(ClaimWalk.pickChunk(Set.of(), random, c -> true).isEmpty());
    }

    @Test
    void pickCoversEveryChunkEqually() {
        Set<ChunkPos> claim = ell();
        RandomSource random = RandomSource.create(9);
        Set<ChunkPos> seen = new HashSet<>();
        for (int i = 0; i < 400; i++) ClaimWalk.pickChunk(claim, random, c -> true).ifPresent(seen::add);
        assertEquals(claim, seen);
    }

    @Test
    void columnsAndClampStayInTheChunk() {
        RandomSource random = RandomSource.create(1);
        ChunkPos c = new ChunkPos(-3, 4);
        for (int i = 0; i < 100; i++) {
            BlockPos p = ClaimWalk.randomColumn(c, random, 64);
            assertEquals(c, LandGeometry.of(p));
        }
        BlockPos clamped = ClaimWalk.clampInto(new BlockPos(100, 70, -100), c);
        assertEquals(c, LandGeometry.of(clamped));
        assertEquals(70, clamped.getY());
        assertEquals(0, ClaimWalk.distanceToClaim(clamped, Set.of(c)));
    }
}
